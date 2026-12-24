package com.marketplace.order.service;

import com.marketplace.order.cart.CartClient;
import com.marketplace.order.cart.CartItemSnapshot;
import com.marketplace.order.cart.CartSnapshot;
import com.marketplace.order.catalog.CatalogClient;
import com.marketplace.order.catalog.OfferSnapshot;
import com.marketplace.order.inventory.InventoryClient;
import com.marketplace.order.inventory.ReservationConflictException;
import com.marketplace.order.inventory.ReservationItem;
import com.marketplace.order.payment.PaymentClient;
import com.marketplace.order.payment.PaymentClientException;
import com.marketplace.order.model.CheckoutIdempotency;
import com.marketplace.order.model.Order;
import com.marketplace.order.model.OrderItem;
import com.marketplace.order.model.OrderStatus;
import com.marketplace.order.model.ReturnRequest;
import com.marketplace.order.model.ReturnStatus;
import com.marketplace.order.model.SubOrder;
import com.marketplace.order.model.SubOrderStatusHistory;
import com.marketplace.order.repository.CheckoutIdempotencyRepository;
import com.marketplace.order.repository.OrderRepository;
import com.marketplace.order.repository.ReturnRequestRepository;
import com.marketplace.order.repository.SubOrderStatusHistoryRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);
    private static final int MAX_ID_LENGTH = 128;
    private static final Pattern ID_PATTERN = Pattern.compile("[A-Za-z0-9._:-]+");
    private static final int MAX_EMAIL_LENGTH = 254;

    private final OrderRepository orders;
    private final CheckoutIdempotencyRepository idempotency;
    private final ReturnRequestRepository returns;
    private final SubOrderStatusHistoryRepository history;
    private final CartClient cart;
    private final CatalogClient catalog;
    private final InventoryClient inventory;
    private final PaymentClient payments;
    private final String internalApiKey;
    private final Duration returnWindow;

    public OrderService(OrderRepository orders, CheckoutIdempotencyRepository idempotency,
                        ReturnRequestRepository returns, SubOrderStatusHistoryRepository history,
                        CartClient cart, CatalogClient catalog, InventoryClient inventory,
                        PaymentClient payments,
                        @Value("${internal.api-key}") String internalApiKey,
                        @Value("${returns.window-days:10}") int returnWindowDays) {
        this.orders = orders;
        this.idempotency = idempotency;
        this.returns = returns;
        this.history = history;
        this.cart = cart;
        this.catalog = catalog;
        this.inventory = inventory;
        this.payments = payments;
        this.internalApiKey = internalApiKey;
        this.returnWindow = Duration.ofDays(returnWindowDays);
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
        saved.getSubOrders().forEach(subOrder ->
                recordHistory(subOrder.getId(), subOrder.getStatus(), saved.getCreatedAt(), "checkout"));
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
        Instant now = Instant.now();
        order.getSubOrders().forEach(subOrder ->
                recordHistory(subOrder.getId(), OrderStatus.PAID, now, "payment-approved"));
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
        Instant now = Instant.now();
        order.getSubOrders().forEach(subOrder ->
                recordHistory(subOrder.getId(), OrderStatus.CANCELLED, now, "payment-rejected"));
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
                                 String status, Instant deliveredAt) {
    }

    public record ReturnResponse(String id, String orderId, String subOrderId, String buyerEmail,
                                 String reason, String status, Instant createdAt,
                                 Instant resolvedAt, String resolutionNote, String refundId,
                                 BigDecimal refundAmountArs, String refundLastError) {
    }

    public record CreateReturnRequest(String reason) {
    }

    public record ResolveReturnRequest(String note) {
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
        Instant now = Instant.now();
        switch (target) {
            case PREPARING -> subOrder.markPreparing();
            case SHIPPED -> subOrder.markShipped();
            case DELIVERED -> subOrder.markDelivered(now);
            default -> throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "estado no soportado para una suborden: " + target);
        }
        recordHistory(subOrder.getId(), target, now, "shipping");
        order.refreshStatusFromSubOrders();
        Order saved = orders.save(order);
        return detail(saved, findSubOrder(saved, subOrderId));
    }

    public ReturnResponse createReturn(String buyerEmail, String orderId, String subOrderId,
                                        CreateReturnRequest request) {
        requireId(orderId, "orderId");
        requireId(subOrderId, "subOrderId");
        if (request == null || request.reason() == null || request.reason().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "reason es obligatorio");
        }
        String reason = request.reason().trim();
        if (reason.length() > 500) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "reason no puede superar los 500 caracteres");
        }
        Order order = detail(buyerEmail, orderId);
        SubOrder subOrder = findSubOrder(order, subOrderId);
        if (returns.existsBySubOrderIdAndStatus(subOrderId, ReturnStatus.PENDING)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "ya existe una solicitud de devolución abierta para la suborden");
        }
        if (subOrder.getStatus() != OrderStatus.DELIVERED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "solo se pueden devolver subórdenes entregadas");
        }
        if (subOrder.getDeliveredAt() == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "la suborden no tiene fecha de entrega registrada");
        }
        Instant now = Instant.now();
        if (subOrder.getDeliveredAt().plus(returnWindow).isBefore(now)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "la ventana de devolución venció");
        }
        ReturnRequest created = returns.save(new ReturnRequest(UUID.randomUUID().toString(),
                order.getId(), subOrder.getId(), buyerEmail, reason, now));
        subOrder.markReturnRequested();
        recordHistory(subOrder.getId(), OrderStatus.RETURN_REQUESTED, now, "return-requested:" + created.getId());
        order.refreshStatusFromSubOrders();
        orders.save(order);
        return toResponse(created);
    }

    public List<ReturnResponse> myReturns(String buyerEmail) {
        return returns.findByBuyerEmailOrderByCreatedAtDesc(buyerEmail).stream()
                .map(this::toResponse)
                .toList();
    }

    public ReturnResponse getReturnFor(String id, String buyerEmail, boolean staff) {
        ReturnRequest returnRequest = findReturn(id);
        if (!staff && !returnRequest.getBuyerEmail().equals(buyerEmail)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "la devolución pertenece a otro comprador");
        }
        return toResponse(returnRequest);
    }

    /**
     * Aprueba la devolución y deja la orden en REFUND_PENDING. El reembolso se
     * confirma recién cuando payment-service informa que fue efectivizado; ante
     * un fallo del proveedor o de payment-service queda pendiente de reintento.
     */
    public ReturnResponse approveReturn(String id, ResolveReturnRequest request) {
        return approveReturn(id, request, "order-service");
    }

    public ReturnResponse approveReturn(String id, ResolveReturnRequest request, String actor) {
        ReturnRequest returnRequest = findReturn(id);
        if (returnRequest.getStatus() == ReturnStatus.REFUNDED) {
            return toResponse(returnRequest);
        }
        if (returnRequest.getStatus() == ReturnStatus.REFUND_PENDING) {
            advanceRefund(returnRequest);
            return toResponse(returnRequest);
        }
        if (returnRequest.getStatus() != ReturnStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "la solicitud no está pendiente");
        }
        Order order = find(returnRequest.getOrderId());
        SubOrder subOrder = findSubOrder(order, returnRequest.getSubOrderId());
        if (subOrder.getStatus() != OrderStatus.RETURN_REQUESTED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "la suborden no está en estado de devolución solicitada");
        }
        Instant now = Instant.now();
        String note = normalizeNote(request);
        String requestedBy = actor == null || actor.isBlank() ? "order-service" : actor;
        returnRequest.markRefundPending(now, note, subOrder.getSubtotalArs(), requestedBy);
        subOrder.markRefundPending();
        recordHistory(subOrder.getId(), OrderStatus.REFUND_PENDING, now,
                "return-approved:" + returnRequest.getId());
        order.refreshStatusFromSubOrders();
        orders.save(order);
        returns.save(returnRequest);
        advanceRefund(returnRequest);
        return toResponse(returnRequest);
    }

    /**
     * Reintenta los reembolsos pendientes. Expuesto internamente y ejecutado por
     * el scheduler; usa la misma clave de idempotencia en payment-service.
     */
    public void retryPendingRefunds(String apiKey) {
        requireInternalKey(apiKey);
        for (ReturnRequest pending : returns.findByStatus(ReturnStatus.REFUND_PENDING)) {
            try {
                advanceRefund(pending);
            } catch (RuntimeException exception) {
                log.warn("reintento de reembolso de la devolución {} falló: {}",
                        pending.getId(), exception.getMessage());
            }
        }
    }

    private void advanceRefund(ReturnRequest returnRequest) {
        Order order;
        try {
            order = find(returnRequest.getOrderId());
        } catch (RuntimeException exception) {
            recordRefundFailure(returnRequest, message(exception));
            return;
        }
        try {
            PaymentClient.RefundSnapshot snapshot;
            if (returnRequest.getRefundId() == null) {
                PaymentClient.PaymentSnapshot payment = payments.byOrder(order.getId());
                if (!"APPROVED".equals(payment.status())) {
                    recordRefundFailure(returnRequest, "el pago de la orden no está aprobado");
                    return;
                }
                snapshot = payments.createRefund(new PaymentClient.CreateRefundRequest(
                        payment.id(), returnRequest.getId(), returnRequest.getId(),
                        returnRequest.getRefundRequestedBy(), returnRequest.getRefundAmountArs(),
                        returnRequest.getReason()));
                returnRequest.setRefundId(snapshot.id());
            } else {
                snapshot = payments.retryRefund(returnRequest.getRefundId());
            }
            if ("REFUNDED".equals(snapshot.status())) {
                confirmRefunded(returnRequest, order, snapshot.id());
            } else {
                recordRefundFailure(returnRequest, snapshot.lastError() == null
                        ? "reembolso pendiente de confirmación" : snapshot.lastError());
            }
        } catch (PaymentClientException | RestClientException exception) {
            recordRefundFailure(returnRequest, message(exception));
        }
    }

    private void confirmRefunded(ReturnRequest returnRequest, Order order, String refundId) {
        Instant now = Instant.now();
        if (returnRequest.getRefundId() == null) {
            returnRequest.setRefundId(refundId);
        }
        returnRequest.markRefunded(now);
        SubOrder subOrder = findSubOrder(order, returnRequest.getSubOrderId());
        subOrder.markRefunded();
        recordHistory(subOrder.getId(), OrderStatus.REFUNDED, now,
                "refund-confirmed:" + returnRequest.getId());
        order.refreshStatusFromSubOrders();
        orders.save(order);
        returns.save(returnRequest);
    }

    private void recordRefundFailure(ReturnRequest returnRequest, String error) {
        returnRequest.setRefundLastError(error);
        returns.save(returnRequest);
        log.warn("devolución {} con reembolso pendiente: {}", returnRequest.getId(), error);
    }

    private String message(RuntimeException exception) {
        String message = exception.getMessage();
        return message == null ? exception.getClass().getSimpleName() : message;
    }

    public ReturnResponse rejectReturn(String id, ResolveReturnRequest request) {
        ReturnRequest returnRequest = findReturn(id);
        if (returnRequest.getStatus() == ReturnStatus.REJECTED) {
            return toResponse(returnRequest);
        }
        if (returnRequest.getStatus() != ReturnStatus.PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "la solicitud no está pendiente");
        }
        Order order = find(returnRequest.getOrderId());
        SubOrder subOrder = findSubOrder(order, returnRequest.getSubOrderId());
        if (subOrder.getStatus() != OrderStatus.RETURN_REQUESTED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "la suborden no está en estado de devolución solicitada");
        }
        Instant now = Instant.now();
        String note = normalizeNote(request);
        returnRequest.markRejected(now, note);
        subOrder.restoreDelivered();
        recordHistory(subOrder.getId(), OrderStatus.DELIVERED, now, "return-rejected:" + returnRequest.getId());
        order.refreshStatusFromSubOrders();
        orders.save(order);
        return toResponse(returns.save(returnRequest));
    }

    private ReturnRequest findReturn(String id) {
        requireId(id, "id");
        return returns.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "solicitud de devolución no encontrada"));
    }

    private String normalizeNote(ResolveReturnRequest request) {
        if (request == null || request.note() == null || request.note().isBlank()) {
            return null;
        }
        String note = request.note().trim();
        if (note.length() > 500) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "note no puede superar los 500 caracteres");
        }
        return note;
    }

    private ReturnResponse toResponse(ReturnRequest request) {
        return new ReturnResponse(request.getId(), request.getOrderId(), request.getSubOrderId(),
                request.getBuyerEmail(), request.getReason(), request.getStatus().name(),
                request.getCreatedAt(), request.getResolvedAt(), request.getResolutionNote(),
                request.getRefundId(), request.getRefundAmountArs(), request.getRefundLastError());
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
                subOrder.getSellerId(), subOrder.getStatus().name(), subOrder.getDeliveredAt());
    }

    private void recordHistory(String subOrderId, OrderStatus status, Instant at, String note) {
        history.save(new SubOrderStatusHistory(UUID.randomUUID().toString(), subOrderId, status, at, note));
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
