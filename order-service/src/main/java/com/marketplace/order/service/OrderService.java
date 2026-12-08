package com.marketplace.order.service;

import com.marketplace.order.cart.CartClient;
import com.marketplace.order.cart.CartItemSnapshot;
import com.marketplace.order.cart.CartSnapshot;
import com.marketplace.order.catalog.CatalogClient;
import com.marketplace.order.catalog.OfferSnapshot;
import com.marketplace.order.inventory.InventoryClient;
import com.marketplace.order.inventory.ReservationConflictException;
import com.marketplace.order.inventory.ReservationItem;
import com.marketplace.order.model.CheckoutIdempotency;
import com.marketplace.order.model.Order;
import com.marketplace.order.model.OrderItem;
import com.marketplace.order.model.OrderStatus;
import com.marketplace.order.model.SubOrder;
import com.marketplace.order.repository.CheckoutIdempotencyRepository;
import com.marketplace.order.repository.OrderRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class OrderService {

    private static final int MAX_ID_LENGTH = 128;
    private static final Pattern ID_PATTERN = Pattern.compile("[A-Za-z0-9._:-]+");
    private static final int MAX_EMAIL_LENGTH = 254;

    private final OrderRepository orders;
    private final CheckoutIdempotencyRepository idempotency;
    private final CartClient cart;
    private final CatalogClient catalog;
    private final InventoryClient inventory;
    private final String internalApiKey;

    public OrderService(OrderRepository orders, CheckoutIdempotencyRepository idempotency,
                        CartClient cart, CatalogClient catalog, InventoryClient inventory,
                        @Value("${internal.api-key}") String internalApiKey) {
        this.orders = orders;
        this.idempotency = idempotency;
        this.cart = cart;
        this.catalog = catalog;
        this.inventory = inventory;
        this.internalApiKey = internalApiKey;
    }

    public record CheckoutResult(Order order, boolean replayed) {
    }

    public record OrderPage(List<Order> items, long total, int page, int size) {
    }

    /**
     * Crea la orden a partir del carrito. Con Idempotency-Key, el mismo
     * comprador que reintenta obtiene la orden original en lugar de una nueva.
     * El carrito se vacía al final del checkout.
     */
    public synchronized CheckoutResult checkout(String buyerEmail, String authorization,
                                                String idempotencyKey) {
        String key = normalizeKey(idempotencyKey);
        if (key != null) {
            CheckoutIdempotency previous = idempotency
                    .findByBuyerEmailAndIdempotencyKey(buyerEmail, key)
                    .orElse(null);
            if (previous != null) {
                Order existing = find(previous.getOrderId());
                cart.clear(authorization);
                return new CheckoutResult(existing, true);
            }
        }

        CartSnapshot snapshot = cart.ownCart(authorization);
        if (snapshot == null || snapshot.items().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "el carrito está vacío");
        }

        List<Map<String, Object>> issues = new ArrayList<>();
        Map<String, List<OrderItem>> bySeller = new LinkedHashMap<>();
        for (CartItemSnapshot item : snapshot.items()) {
            OfferSnapshot offer = catalog.offer(item.offerId());
            if (offer == null || !offer.available()) {
                issues.add(issue(item.offerId(), "UNAVAILABLE"));
                continue;
            }
            if (offer.priceArs().compareTo(item.unitPriceArs()) != 0) {
                Map<String, Object> issue = issue(item.offerId(), "PRICE_CHANGED");
                issue.put("cartPriceArs", item.unitPriceArs());
                issue.put("currentPriceArs", offer.priceArs());
                issues.add(issue);
                continue;
            }
            if (offer.stock() < item.quantity()) {
                Map<String, Object> issue = issue(item.offerId(), "INSUFFICIENT_STOCK");
                issue.put("requested", item.quantity());
                issue.put("available", offer.stock());
                issues.add(issue);
                continue;
            }
            bySeller.computeIfAbsent(offer.sellerId(), seller -> new ArrayList<>())
                    .add(new OrderItem(offer.offerId(), offer.productId(), offer.name(),
                            offer.priceArs(), item.quantity()));
        }

        if (!issues.isEmpty()) {
            throw new CheckoutConflictException(issues);
        }

        String orderId = UUID.randomUUID().toString();
        List<ReservationItem> reservationItems = snapshot.items().stream()
                .map(item -> new ReservationItem(item.offerId(), item.quantity()))
                .toList();
        try {
            inventory.reserve(orderId, reservationItems);
        } catch (ReservationConflictException exception) {
            throw new CheckoutConflictException(exception.getIssues());
        }

        Order order = new Order(orderId, buyerEmail, Instant.now(),
                OrderStatus.PENDING_PAYMENT);
        bySeller.forEach((sellerId, sellerItems) ->
                order.addSubOrder(new SubOrder(UUID.randomUUID().toString(), sellerId,
                        OrderStatus.PENDING_PAYMENT, sellerItems)));
        Order saved = orders.save(order);
        if (key != null) {
            idempotency.save(new CheckoutIdempotency(buyerEmail, key, saved.getId(),
                    Instant.now()));
        }
        cart.clear(authorization);
        return new CheckoutResult(saved, false);
    }

    public OrderPage history(String buyerEmail, int page, int size) {
        if (page < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "page debe ser mayor o igual a 0");
        }
        if (size < 1 || size > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "size debe estar entre 1 y 100");
        }
        Page<Order> result = orders.findByBuyerEmailOrderByCreatedAtDesc(buyerEmail,
                PageRequest.of(page, size));
        return new OrderPage(result.getContent(), result.getTotalElements(), page, size);
    }

    private String normalizeKey(String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            return null;
        }
        String key = idempotencyKey.trim();
        if (key.length() > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Idempotency-Key no puede superar los 100 caracteres");
        }
        return key;
    }

    public Order detail(String buyerEmail, String id) {
        requireId(id, "id");
        Order order = orders.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "orden no encontrada"));
        if (!order.getBuyerEmail().equals(buyerEmail)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "la orden pertenece a otro comprador");
        }
        return order;
    }

    /**
     * Callback interno desde payment-service cuando el pago fue aprobado.
     * Idempotente: si la orden ya está pagada responde igual sin volver a escribir.
     */
    public Order markPaid(String id, String apiKey) {
        requireInternalKey(apiKey);
        Order order = find(id);
        if (order.getStatus() == OrderStatus.PAID) {
            return order;
        }
        if (order.getStatus() != OrderStatus.PENDING_PAYMENT) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "la orden no está pendiente de pago");
        }
        order.markPaid();
        return orders.save(order);
    }

    /**
     * Callback interno desde payment-service cuando el pago fue rechazado o venció.
     */
    public Order cancel(String id, String apiKey) {
        requireInternalKey(apiKey);
        Order order = find(id);
        if (order.getStatus() == OrderStatus.CANCELLED) {
            return order;
        }
        if (order.getStatus() != OrderStatus.PENDING_PAYMENT) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "la orden ya no se puede cancelar");
        }
        order.cancel();
        return orders.save(order);
    }

    private Order find(String id) {
        requireId(id, "id");
        return orders.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "orden no encontrada"));
    }

    public record VerifiedPurchase(boolean verified, String orderId, String subOrderId) {
    }

    /**
     * Consulta interna de la orden completa para que invoicing-service emita
     * los comprobantes sin depender de un token del comprador.
     */
    public Order internal(String id, String apiKey) {
        requireInternalKey(apiKey);
        return find(id);
    }

    /**
     * Órdenes creadas dentro de un rango, para los reportes del backoffice.
     */
    public List<Order> report(Instant from, Instant to, String apiKey) {
        requireInternalKey(apiKey);
        if (from == null || to == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "from y to son obligatorios");
        }
        if (from.isAfter(to)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "from no puede ser posterior a to");
        }
        return orders.findByCreatedAtBetweenOrderByCreatedAtAsc(from, to);
    }

    /**
     * Verificación interna para review-service: indica si el comprador tiene
     * una suborden entregada que contenga el producto.
     */
    public VerifiedPurchase verifiedPurchase(String buyerEmail, String productId, String apiKey) {
        requireInternalKey(apiKey);
        if (buyerEmail == null || buyerEmail.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "buyerEmail es obligatorio");
        }
        if (buyerEmail.trim().length() > MAX_EMAIL_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "buyerEmail inválido");
        }
        requireId(productId, "productId");
        for (Order order : orders.findByBuyerEmail(buyerEmail.trim())) {
            for (SubOrder subOrder : order.getSubOrders()) {
                if (subOrder.getStatus() != OrderStatus.DELIVERED) {
                    continue;
                }
                boolean contains = subOrder.getItems().stream()
                        .anyMatch(item -> productId.trim().equals(item.getProductId()));
                if (contains) {
                    return new VerifiedPurchase(true, order.getId(), subOrder.getId());
                }
            }
        }
        return new VerifiedPurchase(false, null, null);
    }

    public record SubOrderDetail(String id, String orderId, String buyerEmail, String sellerId,
                                 String status) {
    }

    /**
     * Consulta interna de una suborden para que shipping-service arme el envío.
     */
    public SubOrderDetail subOrder(String subOrderId, String apiKey) {
        requireInternalKey(apiKey);
        Order order = findBySubOrder(subOrderId);
        return detail(order, findSubOrder(order, subOrderId));
    }

    /**
     * Transición interna disparada por shipping-service al crear o mover un envío.
     * Idempotente: repetir el mismo estado responde igual sin escribir.
     */
    public SubOrderDetail updateSubOrderStatus(String subOrderId, String status, String apiKey) {
        requireInternalKey(apiKey);
        Order order = findBySubOrder(subOrderId);
        SubOrder subOrder = findSubOrder(order, subOrderId);
        OrderStatus target = parseSubOrderStatus(status);
        if (subOrder.getStatus() == target) {
            return detail(order, subOrder);
        }
        if (!canTransition(subOrder.getStatus(), target)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "transición inválida de " + subOrder.getStatus() + " a " + target);
        }
        switch (target) {
            case PREPARING -> subOrder.markPreparing();
            case SHIPPED -> subOrder.markShipped();
            case DELIVERED -> subOrder.markDelivered();
            default -> throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "estado no soportado para una suborden: " + target);
        }
        order.refreshStatusFromSubOrders();
        Order saved = orders.save(order);
        return detail(saved, findSubOrder(saved, subOrderId));
    }

    private Order findBySubOrder(String subOrderId) {
        requireId(subOrderId, "subOrderId");
        return orders.findBySubOrderId(subOrderId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "suborden no encontrada"));
    }

    private SubOrder findSubOrder(Order order, String subOrderId) {
        return order.getSubOrders().stream()
                .filter(subOrder -> subOrder.getId().equals(subOrderId))
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "suborden no encontrada"));
    }

    private SubOrderDetail detail(Order order, SubOrder subOrder) {
        return new SubOrderDetail(subOrder.getId(), order.getId(), order.getBuyerEmail(),
                subOrder.getSellerId(), subOrder.getStatus().name());
    }

    private OrderStatus parseSubOrderStatus(String status) {
        if (status == null || status.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "status es obligatorio");
        }
        try {
            return OrderStatus.valueOf(status.trim().toUpperCase());
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "status inválido: " + status);
        }
    }

    /**
     * Los envíos a domicilio pasan por SHIPPED, pero el retiro en sucursal o en
     * el local del vendedor se entrega directo desde PREPARING.
     */
    private boolean canTransition(OrderStatus current, OrderStatus target) {
        return switch (current) {
            case PAID -> target == OrderStatus.PREPARING;
            case PREPARING -> target == OrderStatus.SHIPPED || target == OrderStatus.DELIVERED;
            case SHIPPED -> target == OrderStatus.DELIVERED;
            default -> false;
        };
    }

    private void requireInternalKey(String apiKey) {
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
