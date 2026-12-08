package com.marketplace.shipping.service;

import com.marketplace.shipping.model.DeliveryType;
import com.marketplace.shipping.model.Destination;
import com.marketplace.shipping.model.PackageInfo;
import com.marketplace.shipping.model.ProcessedWebhookEvent;
import com.marketplace.shipping.model.Shipment;
import com.marketplace.shipping.model.ShipmentStatus;
import com.marketplace.shipping.order.OrderClient;
import com.marketplace.shipping.order.SubOrderSnapshot;
import com.marketplace.shipping.repository.ProcessedWebhookEventRepository;
import com.marketplace.shipping.repository.ShipmentRepository;
import com.marketplace.shipping.seller.SellerClient;
import com.marketplace.shipping.seller.SellerSnapshot;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class ShipmentService {

    private static final int MAX_ID_LENGTH = 128;
    private static final Pattern ID_PATTERN = Pattern.compile("[A-Za-z0-9._:-]+");
    private static final int MAX_TEXT_LENGTH = 200;
    private static final int MAX_CARRIER_LENGTH = 100;
    private static final int MAX_DESCRIPTION_LENGTH = 500;

    private final ShipmentRepository shipments;
    private final ProcessedWebhookEventRepository webhookEvents;
    private final OrderClient orders;
    private final SellerClient sellers;
    private final QuoteEngine quotes;
    private final String internalApiKey;

    public ShipmentService(ShipmentRepository shipments,
                           ProcessedWebhookEventRepository webhookEvents,
                           OrderClient orders, SellerClient sellers, QuoteEngine quotes,
                           @Value("${internal.api-key}") String internalApiKey) {
        this.shipments = shipments;
        this.webhookEvents = webhookEvents;
        this.orders = orders;
        this.sellers = sellers;
        this.quotes = quotes;
        this.internalApiKey = internalApiKey;
    }

    @Transactional
    public ShipmentView create(String authorization, String sellerEmail, ShipmentInput input) {
        if (input == null) {
            throw new InvalidShipmentException("el envío es obligatorio");
        }
        if (isBlank(input.subOrderId())) {
            throw new InvalidShipmentException("subOrderId es obligatorio");
        }
        requireId(input.subOrderId(), "subOrderId");
        if (isBlank(input.recipientName())) {
            throw new InvalidShipmentException("recipientName es obligatorio");
        }
        requireMaxLength(input.recipientName().trim(), "recipientName", MAX_TEXT_LENGTH);
        validateDestination(input.destination());
        if (input.packageInfo() == null) {
            throw new InvalidShipmentException("packageInfo es obligatorio");
        }
        if (isBlank(input.carrier())) {
            throw new InvalidShipmentException("carrier es obligatorio");
        }
        requireMaxLength(input.carrier().trim(), "carrier", MAX_CARRIER_LENGTH);
        if (input.pickupAddress() != null) {
            requireMaxLength(input.pickupAddress().trim(), "pickupAddress", MAX_TEXT_LENGTH);
        }

        SellerSnapshot seller = sellers.me(authorization);
        if (!"APPROVED".equalsIgnoreCase(seller.status())) {
            throw new ShipmentConflictException("el vendedor todavía no está aprobado");
        }

        SubOrderSnapshot subOrder = orders.subOrder(input.subOrderId());
        if (!subOrder.sellerId().equals(seller.id())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "la suborden pertenece a otro vendedor");
        }
        if (!"PAID".equals(subOrder.status()) && !"PREPARING".equals(subOrder.status())) {
            throw new ShipmentConflictException(
                    "la suborden no está lista para despachar: " + subOrder.status());
        }
        if (shipments.findBySubOrderId(subOrder.id()).isPresent()) {
            throw new ShipmentConflictException("la suborden ya tiene un envío");
        }

        QuoteEngine.Quote quote = quotes.quote(new QuoteEngine.QuoteRequest(
                input.destination().postalCode(), input.packageInfo().weightGrams(),
                input.packageInfo().lengthCm(), input.packageInfo().widthCm(),
                input.packageInfo().heightCm()));
        QuoteEngine.Option option = quotes.option(quote, input.carrier());
        DeliveryType deliveryType = DeliveryType.valueOf(option.deliveryType());
        String pickupAddress = pickupAddress(deliveryType, input.pickupAddress(), option);

        Instant now = Instant.now();
        Shipment shipment = Shipment.empty();
        shipment.setId("ship-" + UUID.randomUUID());
        shipment.setSubOrderId(subOrder.id());
        shipment.setOrderId(subOrder.orderId());
        shipment.setSellerId(seller.id());
        shipment.setSellerEmail(seller.email());
        shipment.setSellerName(seller.legalName());
        shipment.setBuyerEmail(subOrder.buyerEmail());
        shipment.setTrackingNumber(trackingNumber());
        shipment.setCarrier(option.carrier());
        shipment.setDeliveryType(deliveryType);
        shipment.setStatus(ShipmentStatus.LABEL_CREATED);
        shipment.setPriceArs(option.priceArs());
        shipment.setEstimatedDays(option.estimatedDays());
        shipment.setRecipientName(input.recipientName().trim());
        shipment.setDestination(new Destination(input.destination().postalCode().trim(),
                input.destination().street().trim(), input.destination().city().trim(),
                input.destination().province().trim()));
        shipment.setPackageInfo(input.packageInfo());
        shipment.setPickupAddress(pickupAddress);
        shipment.setCreatedAt(now);
        shipment.setUpdatedAt(now);
        shipment.addEvent(ShipmentStatus.LABEL_CREATED.name(), "Etiqueta generada", now);

        orders.updateStatus(subOrder.id(), "PREPARING");
        return view(shipments.save(shipment));
    }

    public ShipmentView get(String email, String id) {
        return view(requireRead(email, id));
    }

    public ShipmentView bySubOrder(String email, String subOrderId) {
        requireId(subOrderId, "subOrderId");
        Shipment shipment = shipments.findBySubOrderId(subOrderId)
                .orElseThrow(() -> new ShipmentNotFoundException(subOrderId));
        requireAccess(email, shipment);
        return view(shipment);
    }

    public Shipment requireRead(String email, String id) {
        Shipment shipment = find(id);
        requireAccess(email, shipment);
        return shipment;
    }

    @Transactional
    public ShipmentView updateStatus(String sellerEmail, String id, String status,
                                     String description) {
        Shipment shipment = find(id);
        if (!shipment.getSellerEmail().equals(sellerEmail)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "solo el vendedor puede actualizar el envío");
        }
        if (description != null) {
            requireMaxLength(description.trim(), "description", MAX_DESCRIPTION_LENGTH);
        }
        applyStatus(shipment, parseStatus(status), description);
        return view(shipments.save(shipment));
    }

    @Transactional
    public ShipmentView webhook(String apiKey, String eventId, String trackingNumber,
                                String status, String description) {
        requireKey(apiKey);
        if (isBlank(eventId) || isBlank(trackingNumber) || isBlank(status)) {
            throw new InvalidShipmentException(
                    "eventId, trackingNumber y status son obligatorios");
        }
        requireId(eventId, "eventId");
        requireId(trackingNumber, "trackingNumber");
        if (description != null) {
            requireMaxLength(description.trim(), "description", MAX_DESCRIPTION_LENGTH);
        }
        Shipment shipment = shipments.findByTrackingNumber(trackingNumber)
                .orElseThrow(() -> new ShipmentNotFoundException(trackingNumber));
        if (webhookEvents.existsById(eventId)) {
            return view(shipment);
        }
        applyStatus(shipment, parseStatus(status), description);
        shipments.save(shipment);
        webhookEvents.save(new ProcessedWebhookEvent(eventId, shipment.getId(), Instant.now()));
        return view(shipment);
    }

    public PublicTracking tracking(String trackingNumber) {
        requireId(trackingNumber, "trackingNumber");
        Shipment shipment = shipments.findByTrackingNumber(trackingNumber)
                .orElseThrow(() -> new ShipmentNotFoundException(trackingNumber));
        return new PublicTracking(shipment.getTrackingNumber(), shipment.getCarrier(),
                shipment.getDeliveryType().name(), shipment.getStatus().name(),
                shipment.getEstimatedDays(), shipment.getEvents());
    }

    private void applyStatus(Shipment shipment, ShipmentStatus target, String description) {
        if (shipment.getStatus() == target) {
            return;
        }
        if (!allowed(shipment, target)) {
            throw new ShipmentConflictException("transición inválida de "
                    + shipment.getStatus() + " a " + target);
        }
        switch (target) {
            case PICKED_UP, IN_TRANSIT ->
                    orders.updateStatus(shipment.getSubOrderId(), "SHIPPED");
            case DELIVERED -> orders.updateStatus(shipment.getSubOrderId(), "DELIVERED");
            default -> {
            }
        }
        shipment.setStatus(target);
        shipment.addEvent(target.name(),
                isBlank(description) ? defaultDescription(target) : description.trim(),
                Instant.now());
        shipment.setUpdatedAt(Instant.now());
    }

    private boolean allowed(Shipment shipment, ShipmentStatus target) {
        ShipmentStatus current = shipment.getStatus();
        if (shipment.getDeliveryType() == DeliveryType.HOME_DELIVERY) {
            return switch (current) {
                case LABEL_CREATED ->
                        target == ShipmentStatus.PICKED_UP || target == ShipmentStatus.IN_TRANSIT
                                || target == ShipmentStatus.CANCELLED;
                case PICKED_UP ->
                        target == ShipmentStatus.IN_TRANSIT || target == ShipmentStatus.CANCELLED;
                case IN_TRANSIT ->
                        target == ShipmentStatus.OUT_FOR_DELIVERY
                                || target == ShipmentStatus.DELIVERED;
                case OUT_FOR_DELIVERY -> target == ShipmentStatus.DELIVERED;
                case DELIVERED -> target == ShipmentStatus.RETURNED;
                default -> false;
            };
        }
        return switch (current) {
            case LABEL_CREATED ->
                    target == ShipmentStatus.READY_FOR_PICKUP
                            || target == ShipmentStatus.CANCELLED;
            case READY_FOR_PICKUP ->
                    target == ShipmentStatus.DELIVERED || target == ShipmentStatus.CANCELLED;
            case DELIVERED -> target == ShipmentStatus.RETURNED;
            default -> false;
        };
    }

    private String pickupAddress(DeliveryType deliveryType, String requested, QuoteEngine.Option option) {
        return switch (deliveryType) {
            case HOME_DELIVERY -> null;
            case PICKUP_BRANCH -> option.pickupAddress();
            case PICKUP_SELLER -> {
                if (isBlank(requested)) {
                    throw new InvalidShipmentException(
                            "pickupAddress es obligatorio para retiro en el local del vendedor");
                }
                yield requested.trim();
            }
        };
    }

    private void validateDestination(Destination destination) {
        if (destination == null) {
            throw new InvalidShipmentException("destination es obligatorio");
        }
        if (isBlank(destination.postalCode()) || isBlank(destination.street())
                || isBlank(destination.city()) || isBlank(destination.province())) {
            throw new InvalidShipmentException(
                    "destination requiere postalCode, street, city y province");
        }
        requireMaxLength(destination.postalCode().trim(), "destination.postalCode", MAX_TEXT_LENGTH);
        requireMaxLength(destination.street().trim(), "destination.street", MAX_TEXT_LENGTH);
        requireMaxLength(destination.city().trim(), "destination.city", MAX_TEXT_LENGTH);
        requireMaxLength(destination.province().trim(), "destination.province", MAX_TEXT_LENGTH);
    }

    private Shipment find(String id) {
        requireId(id, "id");
        return shipments.findById(id)
                .orElseThrow(() -> new ShipmentNotFoundException(id));
    }

    private void requireId(String value, String field) {
        if (isBlank(value)) {
            throw new InvalidShipmentException(field + " es obligatorio");
        }
        String trimmed = value.trim();
        if (!trimmed.equals(value) || trimmed.length() > MAX_ID_LENGTH
                || !ID_PATTERN.matcher(trimmed).matches()) {
            throw new InvalidShipmentException(field + " inválido");
        }
    }

    private void requireMaxLength(String value, String field, int max) {
        if (value != null && value.length() > max) {
            throw new InvalidShipmentException(
                    field + " no puede superar los " + max + " caracteres");
        }
    }

    private void requireAccess(String email, Shipment shipment) {
        if (email == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "se requiere autenticación");
        }
        if (!shipment.getBuyerEmail().equals(email)
                && !shipment.getSellerEmail().equals(email)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "el envío pertenece a otro usuario");
        }
    }

    private ShipmentStatus parseStatus(String value) {
        if (isBlank(value)) {
            throw new InvalidShipmentException("status es obligatorio");
        }
        try {
            return ShipmentStatus.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw new InvalidShipmentException("status inválido: " + value);
        }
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

    private String defaultDescription(ShipmentStatus status) {
        return switch (status) {
            case LABEL_CREATED -> "Etiqueta generada";
            case PICKED_UP -> "El envío fue retirado por el operador";
            case IN_TRANSIT -> "El envío está en tránsito";
            case OUT_FOR_DELIVERY -> "El envío está en camino al domicilio";
            case READY_FOR_PICKUP -> "El envío está listo para retirar";
            case DELIVERED -> "El envío fue entregado";
            case CANCELLED -> "El envío fue cancelado";
            case RETURNED -> "El envío fue devuelto";
        };
    }

    private String trackingNumber() {
        return "TRK-" + UUID.randomUUID().toString().replace("-", "")
                .substring(0, 12).toUpperCase(Locale.ROOT);
    }

    private ShipmentView view(Shipment shipment) {
        return new ShipmentView(shipment.getId(), shipment.getSubOrderId(),
                shipment.getOrderId(), shipment.getSellerId(), shipment.getSellerEmail(),
                shipment.getSellerName(), shipment.getBuyerEmail(), shipment.getTrackingNumber(),
                shipment.getCarrier(), shipment.getDeliveryType().name(),
                shipment.getStatus().name(), shipment.getPriceArs(),
                shipment.getEstimatedDays(), shipment.getRecipientName(),
                shipment.getDestination(), shipment.getPackageInfo(), shipment.getPickupAddress(),
                List.copyOf(shipment.getEvents()), shipment.getCreatedAt(),
                shipment.getUpdatedAt());
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
