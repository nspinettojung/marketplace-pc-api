package com.marketplace.inventory.service;

import com.marketplace.inventory.catalog.CatalogStockClient;
import com.marketplace.inventory.catalog.CatalogStockClient.OfferStock;
import com.marketplace.inventory.catalog.CatalogStockConflictException;
import com.marketplace.inventory.model.ReservationItem;
import com.marketplace.inventory.model.ReservationStatus;
import com.marketplace.inventory.model.StockReservation;
import com.marketplace.inventory.repository.StockReservationRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

@Service
public class ReservationService {

    private static final int MAX_ID_LENGTH = 128;
    private static final Pattern ID_PATTERN = Pattern.compile("[A-Za-z0-9._:-]+");
    private static final int MAX_QUANTITY = 999;
    private static final int MAX_ITEMS = 100;

    public record ReserveRequest(String orderId, List<ReservationItem> items) {
    }

    public record ReservationOutcome(StockReservation reservation, boolean created) {
    }

    private final StockReservationRepository reservations;
    private final CatalogStockClient catalog;
    private final Clock clock;
    private final Duration ttl;
    private final String internalApiKey;
    private final Counter stockConflicts;

    public ReservationService(StockReservationRepository reservations, CatalogStockClient catalog,
                              Clock clock,
                              @Value("${inventory.reservation-ttl}") Duration ttl,
                              @Value("${internal.api-key}") String internalApiKey,
                              MeterRegistry meterRegistry) {
        this.reservations = reservations;
        this.catalog = catalog;
        this.clock = clock;
        this.ttl = ttl;
        this.internalApiKey = internalApiKey;
        this.stockConflicts = Counter.builder("marketplace.inventory.stock.conflicts.total")
                .description("Reservas rechazadas por falta de stock")
                .register(meterRegistry);
    }

    /**
     * Reserva stock para una orden. Es idempotente por orderId mientras siga activa;
     * una reserva vencida se puede volver a reservar (el hold anterior ya se liberó).
     * synchronized evita sobreventa entre checkouts concurrentes en esta instancia.
     */
    @Transactional
    public synchronized ReservationOutcome reserve(String apiKey, ReserveRequest request) {
        requireKey(apiKey);
        validate(request);

        Instant now = clock.instant();
        releaseExpiredInternal(now);

        StockReservation existing = reservations.findById(request.orderId()).orElse(null);
        if (existing != null) {
            if (existing.getStatus() == ReservationStatus.ACTIVE
                    || existing.getStatus() == ReservationStatus.CONFIRMED) {
                return new ReservationOutcome(existing, false);
            }
            if (existing.getStatus() == ReservationStatus.RELEASED) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "la reserva anterior fue liberada");
            }
            // EXPIRED: el hold ya se liberó, así que se puede volver a reservar.
        }

        List<Map<String, Object>> issues = new ArrayList<>();
        List<ReservationItem> items = new ArrayList<>();
        for (ReservationItem item : request.items()) {
            OfferStock offer = catalog.offer(item.offerId());
            if (offer == null || !offer.available()) {
                issues.add(issue(item.offerId(), "UNAVAILABLE"));
                continue;
            }
            int reserved = activeReserved(item.offerId());
            int free = offer.stock() - reserved;
            if (free < item.quantity()) {
                Map<String, Object> issue = issue(item.offerId(), "INSUFFICIENT_STOCK");
                issue.put("requested", item.quantity());
                issue.put("available", Math.max(free, 0));
                issues.add(issue);
                continue;
            }
            items.add(item);
        }
        if (!issues.isEmpty()) {
            stockConflicts.increment();
            throw new ReservationConflictException(issues);
        }

        StockReservation saved;
        if (existing != null) {
            existing.renew(now, now.plus(ttl), items);
            saved = reservations.save(existing);
        } else {
            saved = reservations.save(
                    new StockReservation(request.orderId(), now, now.plus(ttl), items));
        }
        return new ReservationOutcome(saved, true);
    }

    @Transactional(readOnly = true)
    public StockReservation get(String apiKey, String orderId) {
        requireKey(apiKey);
        return find(orderId);
    }

    @Transactional
    public StockReservation confirm(String apiKey, String orderId) {
        requireKey(apiKey);
        StockReservation reservation = find(orderId);
        if (reservation.getStatus() == ReservationStatus.CONFIRMED) {
            return reservation;
        }
        if (reservation.getStatus() == ReservationStatus.RELEASED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "la reserva fue liberada");
        }
        if (reservation.getStatus() == ReservationStatus.EXPIRED) {
            // El pago llegó tarde: se re-adquiere el stock si sigue disponible.
            requireStockStillAvailable(reservation);
        }
        try {
            catalog.decreaseAll(orderId, reservation.getItems().stream()
                    .map(item -> new CatalogStockClient.StockLine(item.offerId(), item.quantity()))
                    .toList());
        } catch (CatalogStockConflictException exception) {
            stockConflicts.increment();
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "el stock cambió antes de confirmar la reserva");
        }
        reservation.confirm();
        return reservations.save(reservation);
    }

    @Transactional
    public StockReservation release(String apiKey, String orderId) {
        requireKey(apiKey);
        StockReservation reservation = find(orderId);
        if (reservation.getStatus() == ReservationStatus.CONFIRMED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "la reserva ya fue confirmada");
        }
        if (reservation.getStatus() == ReservationStatus.ACTIVE) {
            reservation.release();
            return reservations.save(reservation);
        }
        return reservation;
    }

    /**
     * Marca como expiradas las reservas activas cuyo TTL venció.
     * Lo invoca el scheduler y también cada reserva nueva.
     */
    @Transactional
    public int releaseExpired() {
        return releaseExpiredInternal(clock.instant());
    }

    private int releaseExpiredInternal(Instant now) {
        return reservations.expireDue(ReservationStatus.EXPIRED,
                ReservationStatus.ACTIVE, now);
    }

    /**
     * Una reserva vencida liberó su hold; para confirmarla se exige que el stock
     * siga alcanzando una vez descontadas las reservas activas de otras órdenes.
     */
    private void requireStockStillAvailable(StockReservation reservation) {
        for (ReservationItem item : reservation.getItems()) {
            OfferStock offer = catalog.offer(item.offerId());
            int reservedByOthers = activeReserved(item.offerId());
            if (offer == null || !offer.available()
                    || offer.stock() - reservedByOthers < item.quantity()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "el stock reservado ya no está disponible");
            }
        }
    }

    private int activeReserved(String offerId) {
        return reservations.findByStatus(ReservationStatus.ACTIVE).stream()
                .flatMap(reservation -> reservation.getItems().stream())
                .filter(item -> item.offerId().equals(offerId))
                .mapToInt(ReservationItem::quantity)
                .sum();
    }

    private StockReservation find(String orderId) {
        requireId(orderId, "orderId");
        return reservations.findById(orderId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "reserva no encontrada"));
    }

    private void requireKey(String apiKey) {
        if (!keyMatches(apiKey)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "clave interna inválida");
        }
    }

    private boolean keyMatches(String apiKey) {
        if (apiKey == null || internalApiKey == null) {
            return false;
        }
        return MessageDigest.isEqual(apiKey.getBytes(StandardCharsets.UTF_8),
                internalApiKey.getBytes(StandardCharsets.UTF_8));
    }

    private void validate(ReserveRequest request) {
        if (request == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "reserva incompleta");
        }
        requireId(request.orderId(), "orderId");
        if (request.items() == null || request.items().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "reserva incompleta");
        }
        if (request.items().size() > MAX_ITEMS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "la reserva no puede superar los " + MAX_ITEMS + " ítems");
        }
        Set<String> offerIds = new HashSet<>();
        for (ReservationItem item : request.items()) {
            if (item == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "ítem de reserva inválido");
            }
            requireId(item.offerId(), "offerId");
            if (item.quantity() < 1 || item.quantity() > MAX_QUANTITY) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "la cantidad debe estar entre 1 y " + MAX_QUANTITY);
            }
            if (!offerIds.add(item.offerId())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "oferta repetida en la reserva");
            }
        }
    }

    private void requireId(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, field + " es obligatorio");
        }
        String trimmed = value.trim();
        if (!trimmed.equals(value) || trimmed.length() > MAX_ID_LENGTH
                || !ID_PATTERN.matcher(trimmed).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, field + " inválido");
        }
    }

    private Map<String, Object> issue(String offerId, String type) {
        Map<String, Object> issue = new LinkedHashMap<>();
        issue.put("offerId", offerId);
        issue.put("type", type);
        return issue;
    }
}
