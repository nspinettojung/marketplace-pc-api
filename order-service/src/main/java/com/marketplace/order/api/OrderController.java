package com.marketplace.order.api;

import com.marketplace.order.model.Order;
import com.marketplace.order.model.OrderItem;
import com.marketplace.order.model.SubOrder;
import com.marketplace.order.repository.SubOrderStatusHistoryRepository;
import com.marketplace.order.service.OrderService;
import com.marketplace.order.settlement.SettlementService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/orders")
public class OrderController {

    private final OrderService orders;
    private final SubOrderStatusHistoryRepository statusHistory;
    private final SettlementService settlements;

    public OrderController(OrderService orders, SubOrderStatusHistoryRepository statusHistory,
                           SettlementService settlements) {
        this.orders = orders;
        this.statusHistory = statusHistory;
        this.settlements = settlements;
    }

    public record ItemResponse(String offerId, String productId, String name,
                               BigDecimal unitPriceArs, int quantity, BigDecimal subtotal) {
    }

    public record StatusHistoryResponse(String status, Instant changedAt, String note) {
    }

    public record SubOrderResponse(String id, String sellerId, String status,
                                   BigDecimal subtotalArs, String category,
                                   List<ItemResponse> items,
                                   Instant deliveredAt, List<StatusHistoryResponse> history) {
    }

    public record OrderResponse(String id, String buyerEmail, Instant createdAt, BigDecimal totalArs,
                                String status, List<SubOrderResponse> subOrders) {
    }

    public record OrderPageResponse(List<OrderResponse> items, long total, int page, int size) {
    }

    @PostMapping
    public ResponseEntity<OrderResponse> checkout(
            Authentication authentication,
            @RequestHeader("Authorization") String authorization,
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey) {
        OrderService.CheckoutResult result = orders.checkout(authentication.getName(),
                authorization, idempotencyKey);
        HttpStatus status = result.replayed() ? HttpStatus.OK : HttpStatus.CREATED;
        return ResponseEntity.status(status).body(toResponse(result.order()));
    }

    @GetMapping
    public OrderPageResponse history(
            Authentication authentication,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size) {
        OrderService.OrderPage result = orders.history(authentication.getName(), page, size);
        return new OrderPageResponse(result.items().stream().map(this::toResponse).toList(),
                result.total(), result.page(), result.size());
    }

    @GetMapping("/{id}")
    public OrderResponse detail(Authentication authentication, @PathVariable("id") String id) {
        return toResponse(orders.detail(authentication.getName(), id));
    }

    @PostMapping("/{id}/payment")
    public OrderResponse markPaid(
            @PathVariable("id") String id,
            @RequestHeader(name = "X-Internal-Api-Key", required = false) String apiKey) {
        return toResponse(orders.markPaid(id, apiKey));
    }

    @PostMapping("/{id}/cancel")
    public OrderResponse cancel(
            @PathVariable("id") String id,
            @RequestHeader(name = "X-Internal-Api-Key", required = false) String apiKey) {
        return toResponse(orders.cancel(id, apiKey));
    }

    public record SubOrderStatusRequest(String status) {
    }

    @GetMapping("/internal/verified-purchase")
    public OrderService.VerifiedPurchase verifiedPurchase(
            @RequestParam(name = "buyerEmail") String buyerEmail,
            @RequestParam(name = "productId") String productId,
            @RequestHeader(name = "X-Internal-Api-Key", required = false) String apiKey) {
        return orders.verifiedPurchase(buyerEmail, productId, apiKey);
    }

    @GetMapping("/internal/{id}")
    public OrderResponse internal(
            @PathVariable("id") String id,
            @RequestHeader(name = "X-Internal-Api-Key", required = false) String apiKey) {
        return toResponse(orders.internal(id, apiKey));
    }

    @GetMapping("/internal/report")
    public List<OrderResponse> report(
            @RequestParam(name = "from") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(name = "to") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestHeader(name = "X-Internal-Api-Key", required = false) String apiKey) {
        return orders.report(from, to, apiKey).stream().map(this::toResponse).toList();
    }

    @GetMapping("/internal/settlement")
    public SettlementService.SettlementResponse settlement(
            @RequestParam(name = "from", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(name = "to", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestHeader(name = "X-Internal-Api-Key", required = false) String apiKey) {
        return settlements.settlement(from, to, apiKey);
    }

    @PostMapping("/internal/returns/refunds/retry")
    public void retryPendingRefunds(
            @RequestHeader(name = "X-Internal-Api-Key", required = false) String apiKey) {
        orders.retryPendingRefunds(apiKey);
    }

    @PostMapping("/{orderId}/sub-orders/{subOrderId}/returns")
    public ResponseEntity<OrderService.ReturnResponse> createReturn(
            Authentication authentication,
            @PathVariable("orderId") String orderId,
            @PathVariable("subOrderId") String subOrderId,
            @RequestBody OrderService.CreateReturnRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(orders.createReturn(authentication.getName(), orderId, subOrderId, request));
    }

    @GetMapping("/returns")
    public List<OrderService.ReturnResponse> myReturns(Authentication authentication) {
        return orders.myReturns(authentication.getName());
    }

    @GetMapping("/returns/{id}")
    public OrderService.ReturnResponse returnDetail(
            Authentication authentication,
            @PathVariable("id") String id) {
        boolean staff = authentication.getAuthorities().stream()
                .anyMatch(authority -> authority.getAuthority().equals("ROLE_ADMIN")
                        || authority.getAuthority().equals("ROLE_SUPPORT"));
        return orders.getReturnFor(id, authentication.getName(), staff);
    }

    @PostMapping("/returns/{id}/approve")
    public OrderService.ReturnResponse approveReturn(
            Authentication authentication,
            @PathVariable("id") String id,
            @RequestBody(required = false) OrderService.ResolveReturnRequest request) {
        return orders.approveReturn(id, request, authentication.getName());
    }

    @PostMapping("/returns/{id}/reject")
    public OrderService.ReturnResponse rejectReturn(
            @PathVariable("id") String id,
            @RequestBody(required = false) OrderService.ResolveReturnRequest request) {
        return orders.rejectReturn(id, request);
    }

    @GetMapping("/sub-orders/{id}")
    public OrderService.SubOrderDetail subOrder(
            @PathVariable("id") String id,
            @RequestHeader(name = "X-Internal-Api-Key", required = false) String apiKey) {
        return orders.subOrder(id, apiKey);
    }

    @PatchMapping("/sub-orders/{id}/status")
    public OrderService.SubOrderDetail updateSubOrderStatus(
            @PathVariable("id") String id,
            @RequestHeader(name = "X-Internal-Api-Key", required = false) String apiKey,
            @RequestBody SubOrderStatusRequest request) {
        if (request == null) {
            throw new org.springframework.web.server.ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "el cuerpo es obligatorio");
        }
        return orders.updateSubOrderStatus(id, request.status(), apiKey);
    }

    private OrderResponse toResponse(Order order) {
        List<String> subOrderIds = order.getSubOrders().stream()
                .map(SubOrder::getId)
                .toList();
        Map<String, List<StatusHistoryResponse>> bySubOrder = new HashMap<>();
        if (!subOrderIds.isEmpty()) {
            for (var entry : statusHistory.findBySubOrderIdInOrderByChangedAtAscIdAsc(subOrderIds)) {
                bySubOrder.computeIfAbsent(entry.getSubOrderId(), ignored -> new ArrayList<>())
                        .add(new StatusHistoryResponse(entry.getStatus().name(),
                                entry.getChangedAt(), entry.getNote()));
            }
        }
        List<SubOrderResponse> subOrders = order.getSubOrders().stream()
                .map(subOrder -> toResponse(subOrder,
                        bySubOrder.getOrDefault(subOrder.getId(), List.of())))
                .toList();
        return new OrderResponse(order.getId(), order.getBuyerEmail(), order.getCreatedAt(),
                order.getTotalArs(), order.getStatus().name(), subOrders);
    }

    private SubOrderResponse toResponse(SubOrder subOrder, List<StatusHistoryResponse> history) {
        List<ItemResponse> items = subOrder.getItems().stream()
                .map(this::toResponse)
                .toList();
        return new SubOrderResponse(subOrder.getId(), subOrder.getSellerId(), subOrder.getStatus().name(),
                subOrder.getSubtotalArs(), categoryOf(subOrder), items, subOrder.getDeliveredAt(), history);
    }

    private String categoryOf(SubOrder subOrder) {
        return subOrder.getItems().stream()
                .map(OrderItem::getProductId)
                .filter(id -> id != null && !id.isBlank())
                .findFirst()
                .map(id -> id.toLowerCase(Locale.ROOT))
                .map(id -> {
                    if (id.contains("gpu") || id.contains("videocard") || id.contains("placa-de-video")) {
                        return "GPU";
                    }
                    if (id.contains("cpu") || id.contains("procesador")) {
                        return "CPU";
                    }
                    if (id.contains("mother") || id.contains("mainboard")) {
                        return "MOTHERBOARD";
                    }
                    return "OTROS";
                })
                .orElse("OTROS");
    }

    private ItemResponse toResponse(OrderItem item) {
        return new ItemResponse(item.getOfferId(), item.getProductId(), item.getName(),
                item.getUnitPriceArs(), item.getQuantity(), item.getSubtotal());
    }
}
