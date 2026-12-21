package com.marketplace.inventory.api;

import com.marketplace.inventory.catalog.CatalogStockClient;
import com.marketplace.inventory.catalog.CatalogStockConflictException;
import com.marketplace.inventory.model.ReservationStatus;
import com.marketplace.inventory.model.StockReservation;
import com.marketplace.inventory.repository.StockReservationRepository;
import com.marketplace.inventory.service.ReservationService;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class InventoryFlowIntegrationTest {

    private static final String KEY = "clave-interna-para-desarrollo-1234567890";
    private static final Instant NOW = Instant.parse("2026-12-04T10:00:00Z");

    @LocalServerPort int port;

    @Autowired FakeCatalogStockClient catalog;
    @Autowired MutableClock clock;
    @Autowired StockReservationRepository reservations;
    @Autowired ReservationService service;
    @Autowired MeterRegistry meterRegistry;

    RestClient http;

    @TestConfiguration
    static class Fakes {

        @Bean
        @Primary
        FakeCatalogStockClient catalogStockClient() {
            return new FakeCatalogStockClient();
        }

        @Bean
        @Primary
        MutableClock mutableClock() {
            return new MutableClock(NOW);
        }
    }

    static class FakeCatalogStockClient implements CatalogStockClient {

        private final Map<String, Integer> stock = new HashMap<>();
        private final Set<String> unavailable = new HashSet<>();
        private final Map<String, Integer> decreases = new HashMap<>();
        private final Set<String> appliedOperations = new HashSet<>();
        private boolean failAfterApplying;

        @Override
        public OfferStock offer(String offerId) {
            if (!stock.containsKey(offerId)) {
                return null;
            }
            int available = stock.get(offerId);
            return new OfferStock(offerId, available,
                    available > 0 && !unavailable.contains(offerId));
        }

        @Override
        public void decreaseAll(String operationId, List<StockLine> items) {
            if (appliedOperations.contains(operationId)) {
                return;
            }
            for (StockLine item : items) {
                Integer current = stock.get(item.offerId());
                if (current == null || current < item.quantity()) {
                    throw new CatalogStockConflictException();
                }
            }
            for (StockLine item : items) {
                int updated = stock.get(item.offerId()) - item.quantity();
                stock.put(item.offerId(), updated);
                decreases.merge(item.offerId(), item.quantity(), Integer::sum);
            }
            appliedOperations.add(operationId);
            if (failAfterApplying) {
                failAfterApplying = false;
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                        "fallo de red simulado");
            }
        }

        void failAfterApplyingOnce() {
            this.failAfterApplying = true;
        }

        void set(String offerId, int quantity, boolean available) {
            stock.put(offerId, quantity);
            if (!available) {
                unavailable.add(offerId);
            }
        }

        int stockOf(String offerId) {
            return stock.getOrDefault(offerId, 0);
        }

        int decreased(String offerId) {
            return decreases.getOrDefault(offerId, 0);
        }

        void reset() {
            stock.clear();
            unavailable.clear();
            decreases.clear();
            appliedOperations.clear();
            failAfterApplying = false;
        }
    }

    static class MutableClock extends Clock {

        private Instant instant;

        MutableClock(Instant instant) {
            this.instant = instant;
        }

        void reset() {
            this.instant = NOW;
        }

        void advance(Duration duration) {
            this.instant = this.instant.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }

    @BeforeEach
    void setUp() {
        http = RestClient.builder().baseUrl("http://localhost:" + port).build();
        catalog.reset();
        clock.reset();
        reservations.deleteAll();
    }

    @Test
    void exposesActiveReservationsGauge() {
        Gauge gauge = meterRegistry.find("marketplace.inventory.reservations.active").gauge();

        assertNotNull(gauge);
        assertEquals(reservations.findByStatus(ReservationStatus.ACTIVE).size(),
                (int) gauge.value());
    }

    @Test
    void reservesStockAndIsIdempotent() {
        catalog.set("offer-1", 5, true);

        ResponseEntity<ReservationController.ReservationResponse> response = http.post()
                .uri("/api/v1/inventory/reservations")
                .header("X-Internal-Api-Key", KEY)
                .body(request("order-1", "offer-1", 2))
                .retrieve().toEntity(ReservationController.ReservationResponse.class);

        assertEquals(201, response.getStatusCode().value());
        ReservationController.ReservationResponse reservation = response.getBody();
        assertNotNull(reservation);
        assertEquals("order-1", reservation.orderId());
        assertEquals("ACTIVE", reservation.status());
        assertEquals(NOW.plus(Duration.ofMinutes(15)), reservation.expiresAt());
        assertEquals(1, reservation.items().size());
        assertEquals("offer-1", reservation.items().get(0).offerId());
        assertEquals(2, reservation.items().get(0).quantity());

        RawResponse again = postRaw("/api/v1/inventory/reservations", KEY,
                request("order-1", "offer-1", 2));

        assertEquals(200, again.status());
        assertTrue(again.body().contains("ACTIVE"));
        assertEquals(1, reservations.count());
    }

    @Test
    void rejectsReservationWhenStockIsInsufficient() {
        catalog.set("offer-1", 1, true);
        double before = counterValue("marketplace.inventory.stock.conflicts.total");

        RawResponse response = postRaw("/api/v1/inventory/reservations", KEY,
                request("order-2", "offer-1", 2));

        assertEquals(409, response.status());
        assertEquals(before + 1, counterValue("marketplace.inventory.stock.conflicts.total"));
        assertTrue(response.body().contains("\"type\":\"INSUFFICIENT_STOCK\""));
        assertTrue(response.body().contains("\"requested\":2"));
        assertTrue(response.body().contains("\"available\":1"));
        assertEquals(0, reservations.count());
    }

    @Test
    void discountsActiveReservationsFromAvailability() {
        catalog.set("offer-1", 3, true);
        assertEquals(201, postRaw("/api/v1/inventory/reservations", KEY,
                request("order-3a", "offer-1", 2)).status());

        RawResponse second = postRaw("/api/v1/inventory/reservations", KEY,
                request("order-3b", "offer-1", 2));

        assertEquals(409, second.status());
        assertTrue(second.body().contains("\"available\":1"));
        assertEquals(1, reservations.count());
    }

    @Test
    void rejectsUnknownOfferAsUnavailable() {
        RawResponse response = postRaw("/api/v1/inventory/reservations", KEY,
                request("order-4", "no-existe", 1));

        assertEquals(409, response.status());
        assertTrue(response.body().contains("\"type\":\"UNAVAILABLE\""));
        assertEquals(0, reservations.count());
    }

    @Test
    void rejectsReservationWithoutInternalKey() {
        catalog.set("offer-1", 5, true);

        RawResponse response = postRaw("/api/v1/inventory/reservations", null,
                request("order-5", "offer-1", 1));

        assertEquals(401, response.status());
        assertEquals(0, reservations.count());
    }

    @Test
    void rejectsInvalidReservation() {
        catalog.set("offer-1", 5, true);

        assertEquals(400, postRaw("/api/v1/inventory/reservations", KEY,
                request("order-6", "offer-1", 0)).status());
        assertEquals(400, postRaw("/api/v1/inventory/reservations", KEY,
                new ReservationController.ReserveRequest("order-6b", List.of())).status());
        assertEquals(400, postRaw("/api/v1/inventory/reservations", KEY,
                request("order-6c", "offer-1", 1000)).status());
        assertEquals(400, postRaw("/api/v1/inventory/reservations", KEY,
                request("order-6d", "offer 1", 1)).status());
        assertEquals(400, postRaw("/api/v1/inventory/reservations", KEY,
                request("order 6e", "offer-1", 1)).status());
    }

    @Test
    void confirmDecrementsCatalogStockOnlyOnce() {
        catalog.set("offer-1", 5, true);
        postRaw("/api/v1/inventory/reservations", KEY, request("order-7", "offer-1", 2));

        RawResponse first = postRaw("/api/v1/inventory/reservations/order-7/confirm", KEY, null);
        RawResponse second = postRaw("/api/v1/inventory/reservations/order-7/confirm", KEY, null);

        assertEquals(200, first.status());
        assertTrue(first.body().contains("CONFIRMED"));
        assertEquals(200, second.status());
        assertEquals(3, catalog.stockOf("offer-1"));
        assertEquals(2, catalog.decreased("offer-1"));
    }

    @Test
    void confirmDecreasesAllItemsAtomically() {
        catalog.set("offer-1", 3, true);
        catalog.set("offer-2", 3, true);
        assertEquals(201, postRaw("/api/v1/inventory/reservations", KEY,
                request("order-16", item("offer-1", 2), item("offer-2", 2))).status());

        // el segundo ítem deja de alcanzar antes de confirmar
        catalog.set("offer-2", 1, true);

        RawResponse confirmed = postRaw(
                "/api/v1/inventory/reservations/order-16/confirm", KEY, null);

        assertEquals(409, confirmed.status());
        assertEquals(0, catalog.decreased("offer-1"));
        assertEquals(0, catalog.decreased("offer-2"));
        assertEquals(ReservationStatus.ACTIVE,
                reservations.findById("order-16").orElseThrow().getStatus());
    }

    @Test
    void confirmRetryDoesNotDecrementTwiceAfterNetworkFailure() {
        catalog.set("offer-1", 5, true);
        catalog.set("offer-2", 5, true);
        assertEquals(201, postRaw("/api/v1/inventory/reservations", KEY,
                request("order-17", item("offer-1", 1), item("offer-2", 1))).status());
        // el catálogo aplica el descuento pero la respuesta se pierde
        catalog.failAfterApplyingOnce();

        RawResponse failed = postRaw(
                "/api/v1/inventory/reservations/order-17/confirm", KEY, null);
        assertEquals(502, failed.status());
        assertEquals(ReservationStatus.ACTIVE,
                reservations.findById("order-17").orElseThrow().getStatus());
        assertEquals(1, catalog.decreased("offer-1"));

        RawResponse retried = postRaw(
                "/api/v1/inventory/reservations/order-17/confirm", KEY, null);

        assertEquals(200, retried.status());
        assertTrue(retried.body().contains("CONFIRMED"));
        assertEquals(4, catalog.stockOf("offer-1"));
        assertEquals(1, catalog.decreased("offer-1"));
        assertEquals(4, catalog.stockOf("offer-2"));
        assertEquals(1, catalog.decreased("offer-2"));
    }

    @Test
    void releaseFreesReservedStock() {
        catalog.set("offer-1", 2, true);
        postRaw("/api/v1/inventory/reservations", KEY, request("order-8a", "offer-1", 2));
        assertEquals(409, postRaw("/api/v1/inventory/reservations", KEY,
                request("order-8b", "offer-1", 1)).status());

        RawResponse released = postRaw("/api/v1/inventory/reservations/order-8a/release", KEY, null);
        RawResponse retry = postRaw("/api/v1/inventory/reservations", KEY,
                request("order-8b", "offer-1", 1));

        assertEquals(200, released.status());
        assertTrue(released.body().contains("RELEASED"));
        assertEquals(201, retry.status());
    }

    @Test
    void doesNotReleaseConfirmedReservation() {
        catalog.set("offer-1", 5, true);
        postRaw("/api/v1/inventory/reservations", KEY, request("order-9", "offer-1", 1));
        postRaw("/api/v1/inventory/reservations/order-9/confirm", KEY, null);

        assertEquals(409, postRaw("/api/v1/inventory/reservations/order-9/release", KEY, null).status());
    }

    @Test
    void expiresReservationsAfterTtl() {
        catalog.set("offer-1", 5, true);
        postRaw("/api/v1/inventory/reservations", KEY, request("order-10", "offer-1", 2));

        clock.advance(Duration.ofMinutes(16));
        assertEquals(1, service.releaseExpired());

        StockReservation expired = reservations.findById("order-10").orElseThrow();
        assertEquals(ReservationStatus.EXPIRED, expired.getStatus());
        // el hold vencido no descontó stock del catálogo
        assertEquals(5, catalog.stockOf("offer-1"));
        assertEquals(0, catalog.decreased("offer-1"));
    }

    @Test
    void confirmsExpiredReservationAfterReacquiringStock() {
        catalog.set("offer-1", 5, true);
        postRaw("/api/v1/inventory/reservations", KEY, request("order-11", "offer-1", 2));
        clock.advance(Duration.ofMinutes(16));
        assertEquals(1, service.releaseExpired());

        RawResponse confirmed = postRaw(
                "/api/v1/inventory/reservations/order-11/confirm", KEY, null);

        assertEquals(200, confirmed.status());
        assertTrue(confirmed.body().contains("CONFIRMED"));
        assertEquals(ReservationStatus.CONFIRMED,
                reservations.findById("order-11").orElseThrow().getStatus());
        assertEquals(3, catalog.stockOf("offer-1"));
        assertEquals(2, catalog.decreased("offer-1"));
    }

    @Test
    void rejectsConfirmingExpiredReservationWhenStockWasTaken() {
        catalog.set("offer-1", 2, true);
        postRaw("/api/v1/inventory/reservations", KEY, request("order-12", "offer-1", 2));
        clock.advance(Duration.ofMinutes(16));
        assertEquals(1, service.releaseExpired());
        catalog.set("offer-1", 0, true);

        RawResponse confirmed = postRaw(
                "/api/v1/inventory/reservations/order-12/confirm", KEY, null);

        assertEquals(409, confirmed.status());
        assertEquals(ReservationStatus.EXPIRED,
                reservations.findById("order-12").orElseThrow().getStatus());
        assertEquals(0, catalog.decreased("offer-1"));
    }

    @Test
    void doesNotDisplaceAnotherActiveReservationWhenConfirmingExpired() {
        catalog.set("offer-1", 3, true);
        postRaw("/api/v1/inventory/reservations", KEY, request("order-13a", "offer-1", 2));
        clock.advance(Duration.ofMinutes(16));
        assertEquals(1, service.releaseExpired());
        // otra orden toma el stock que dejó libre la vencida
        assertEquals(201, postRaw("/api/v1/inventory/reservations", KEY,
                request("order-13b", "offer-1", 2)).status());

        RawResponse confirmed = postRaw(
                "/api/v1/inventory/reservations/order-13a/confirm", KEY, null);

        assertEquals(409, confirmed.status());
        assertEquals(ReservationStatus.EXPIRED,
                reservations.findById("order-13a").orElseThrow().getStatus());
        assertEquals(0, catalog.decreased("offer-1"));
    }

    @Test
    void reservesAgainForAnExpiredOrder() {
        catalog.set("offer-1", 5, true);
        postRaw("/api/v1/inventory/reservations", KEY, request("order-14", "offer-1", 2));
        clock.advance(Duration.ofMinutes(16));
        assertEquals(1, service.releaseExpired());

        ResponseEntity<ReservationController.ReservationResponse> renewed = http.post()
                .uri("/api/v1/inventory/reservations")
                .header("X-Internal-Api-Key", KEY)
                .body(request("order-14", "offer-1", 3))
                .retrieve().toEntity(ReservationController.ReservationResponse.class);

        assertEquals(201, renewed.getStatusCode().value());
        assertNotNull(renewed.getBody());
        assertEquals("ACTIVE", renewed.getBody().status());
        assertEquals(NOW.plus(Duration.ofMinutes(31)), renewed.getBody().expiresAt());
        assertEquals(3, renewed.getBody().items().get(0).quantity());
        assertEquals(ReservationStatus.ACTIVE,
                reservations.findById("order-14").orElseThrow().getStatus());
    }

    @Test
    void rejectsConfirmingReleasedReservation() {
        catalog.set("offer-1", 5, true);
        postRaw("/api/v1/inventory/reservations", KEY, request("order-15", "offer-1", 1));
        postRaw("/api/v1/inventory/reservations/order-15/release", KEY, null);

        assertEquals(409, postRaw(
                "/api/v1/inventory/reservations/order-15/confirm", KEY, null).status());
        assertEquals(0, catalog.decreased("offer-1"));
    }

    @Test
    void returnsNotFoundForUnknownReservation() {
        assertEquals(404, postRaw("/api/v1/inventory/reservations/no-existe/confirm", KEY, null).status());
        assertEquals(404, postRaw("/api/v1/inventory/reservations/no-existe/release", KEY, null).status());
        assertEquals(404, getRaw("/api/v1/inventory/reservations/no-existe", KEY).status());
    }

    private double counterValue(String name) {
        Counter counter = meterRegistry.find(name).counter();
        assertNotNull(counter, "debe existir el contador " + name);
        return counter.count();
    }

    private ReservationController.ReserveRequest request(String orderId, String offerId, int quantity) {
        return new ReservationController.ReserveRequest(orderId,
                List.of(new ReservationController.ItemRequest(offerId, quantity)));
    }

    private ReservationController.ReserveRequest request(String orderId,
                                                         ReservationController.ItemRequest... items) {
        return new ReservationController.ReserveRequest(orderId, List.of(items));
    }

    private ReservationController.ItemRequest item(String offerId, int quantity) {
        return new ReservationController.ItemRequest(offerId, quantity);
    }

    private RawResponse postRaw(String path, String key, Object body) {
        var spec = http.post().uri(path);
        if (key != null) {
            spec = spec.header("X-Internal-Api-Key", key);
        }
        if (body != null) {
            spec = spec.body(body);
        }
        return spec.exchange((request, response) -> new RawResponse(
                response.getStatusCode().value(),
                new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8)));
    }

    private RawResponse getRaw(String path, String key) {
        var spec = http.get().uri(path);
        if (key != null) {
            spec = spec.header("X-Internal-Api-Key", key);
        }
        return spec.exchange((request, response) -> new RawResponse(
                response.getStatusCode().value(),
                new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8)));
    }

    record RawResponse(int status, String body) {
    }
}
