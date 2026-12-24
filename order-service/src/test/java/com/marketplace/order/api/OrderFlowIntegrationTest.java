package com.marketplace.order.api;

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
import com.marketplace.order.model.Order;
import com.marketplace.order.model.OrderItem;
import com.marketplace.order.model.OrderStatus;
import com.marketplace.order.model.ReturnStatus;
import com.marketplace.order.model.SubOrder;
import com.marketplace.order.repository.CheckoutIdempotencyRepository;
import com.marketplace.order.repository.OrderRepository;
import com.marketplace.order.repository.ReturnRequestRepository;
import com.marketplace.order.repository.SubOrderStatusHistoryRepository;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClient;

import javax.crypto.SecretKey;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class OrderFlowIntegrationTest {

    @LocalServerPort int port;

    @Value("${jwt.secret}") String jwtSecret;
    @Value("${internal.api-key}") String internalApiKey;

    @Autowired FakeCart cart;
    @Autowired FakeCatalog catalog;
    @Autowired FakeInventory inventory;
    @Autowired FakePayment payments;
    @Autowired OrderRepository orders;
    @Autowired CheckoutIdempotencyRepository idempotency;
    @Autowired ReturnRequestRepository returns;
    @Autowired SubOrderStatusHistoryRepository statusHistory;

    RestClient http;

    @TestConfiguration
    static class Fakes {

        @Bean
        @Primary
        FakeCart cartClient() {
            return new FakeCart();
        }

        @Bean
        @Primary
        FakeCatalog catalogClient() {
            return new FakeCatalog();
        }

        @Bean
        @Primary
        FakeInventory inventoryClient() {
            return new FakeInventory();
        }

        @Bean
        @Primary
        FakePayment paymentClient() {
            return new FakePayment();
        }
    }

    static class FakeCart implements CartClient {

        private CartSnapshot snapshot;
        private int clears;

        @Override
        public CartSnapshot ownCart(String authorization) {
            return snapshot;
        }

        @Override
        public void clear(String authorization) {
            clears++;
        }

        void set(CartSnapshot snapshot) {
            this.snapshot = snapshot;
        }

        void reset() {
            this.snapshot = new CartSnapshot("cart-1", List.of(), BigDecimal.ZERO);
            this.clears = 0;
        }
    }

    static class FakeCatalog implements CatalogClient {

        private final Map<String, OfferSnapshot> offers = new HashMap<>();

        @Override
        public OfferSnapshot offer(String offerId) {
            return offers.get(offerId);
        }

        void put(OfferSnapshot offer) {
            offers.put(offer.offerId(), offer);
        }

        void reset() {
            offers.clear();
        }
    }

    static class FakeInventory implements InventoryClient {

        record Call(String orderId, List<ReservationItem> items) {
        }

        private final List<Call> reservations = new ArrayList<>();
        private List<Map<String, Object>> failure;

        @Override
        public void reserve(String orderId, List<ReservationItem> items) {
            if (failure != null) {
                throw new ReservationConflictException(failure);
            }
            reservations.add(new Call(orderId, List.copyOf(items)));
        }

        void failWith(List<Map<String, Object>> issues) {
            this.failure = List.copyOf(issues);
        }

        void reset() {
            reservations.clear();
            failure = null;
        }
    }

    static class FakePayment implements PaymentClient {

        record OrderPayment(String orderId, String status, BigDecimal amountArs) {
        }

        private final Map<String, OrderPayment> orderPayments = new HashMap<>();
        private final Map<String, RefundSnapshot> byIdempotencyKey = new HashMap<>();
        private final List<CreateRefundRequest> created = new ArrayList<>();
        private final List<String> retried = new ArrayList<>();
        private RuntimeException failure;
        private String refundStatus = "REFUNDED";
        private String refundError;

        @Override
        public PaymentSnapshot byOrder(String orderId) {
            if (failure != null) {
                throw failure;
            }
            OrderPayment payment = orderPayments.get(orderId);
            if (payment == null) {
                throw new PaymentClientException(404, "orden sin pago");
            }
            return new PaymentSnapshot("pay-" + orderId, payment.orderId(), payment.status(),
                    payment.amountArs(), "MERCADO_PAGO");
        }

        @Override
        public RefundSnapshot createRefund(CreateRefundRequest request) {
            if (failure != null) {
                throw failure;
            }
            RefundSnapshot existing = byIdempotencyKey.get(request.idempotencyKey());
            if (existing != null) {
                return existing;
            }
            created.add(request);
            String refundId = "reemb-" + request.returnId();
            RefundSnapshot snapshot = new RefundSnapshot(refundId, request.paymentId(),
                    request.returnId(), refundStatus, request.amountArs(), null, refundError);
            byIdempotencyKey.put(request.idempotencyKey(), snapshot);
            return snapshot;
        }

        @Override
        public RefundSnapshot refund(String refundId) {
            return byIdempotencyKey.values().stream()
                    .filter(item -> item.id().equals(refundId))
                    .findFirst()
                    .orElseThrow(() -> new PaymentClientException(404, "reembolso no encontrado"));
        }

        @Override
        public RefundSnapshot retryRefund(String refundId) {
            if (failure != null) {
                throw failure;
            }
            retried.add(refundId);
            RefundSnapshot current = refund(refundId);
            RefundSnapshot updated = new RefundSnapshot(current.id(), current.paymentId(),
                    current.returnId(), refundStatus, current.amountArs(),
                    "reemb-" + refundId, refundStatus.equals("REFUNDED") ? null : refundError);
            byIdempotencyKey.put(current.returnId(), updated);
            return updated;
        }

        void putPayment(String orderId, String status, BigDecimal amountArs) {
            orderPayments.put(orderId, new OrderPayment(orderId, status, amountArs));
        }

        void defaultApprovedPayment(String orderId) {
            putPayment(orderId, "APPROVED", new BigDecimal("100000"));
        }

        void failWith(RuntimeException error) {
            this.failure = error;
        }

        void refundOutcome(String status, String error) {
            this.refundStatus = status;
            this.refundError = error;
        }

        void reset() {
            orderPayments.clear();
            byIdempotencyKey.clear();
            created.clear();
            retried.clear();
            failure = null;
            refundStatus = "REFUNDED";
            refundError = null;
        }
    }

    @BeforeEach
    void setUp() {
        http = RestClient.builder().baseUrl("http://localhost:" + port).build();
        cart.reset();
        catalog.reset();
        inventory.reset();
        payments.reset();
        returns.deleteAll();
        statusHistory.deleteAll();
        orders.deleteAll();
        idempotency.deleteAll();
    }

    @Test
    void createsOrderForSingleSeller() {
        cart.set(new CartSnapshot("cart-1", List.of(
                item("offer-1", "cpu-1", "Ryzen 5 7600", "seller-1", "100000", 2)),
                new BigDecimal("200000")));
        catalog.put(offer("offer-1", "cpu-1", "Ryzen 5 7600", "seller-1", "100000", 5, true));

        ResponseEntity<OrderController.OrderResponse> response = http.post()
                .uri("/api/v1/orders")
                .header("Authorization", "Bearer " + token("ana@example.com"))
                .retrieve().toEntity(OrderController.OrderResponse.class);

        assertEquals(201, response.getStatusCode().value());
        OrderController.OrderResponse order = response.getBody();
        assertNotNull(order);
        assertNotNull(order.id());
        assertEquals("PENDING_PAYMENT", order.status());
        assertEquals(0, order.totalArs().compareTo(new BigDecimal("200000")));
        assertEquals(1, order.subOrders().size());

        OrderController.SubOrderResponse subOrder = order.subOrders().get(0);
        assertEquals("seller-1", subOrder.sellerId());
        assertEquals("PENDING_PAYMENT", subOrder.status());
        assertEquals(0, subOrder.subtotalArs().compareTo(new BigDecimal("200000")));
        assertEquals(1, subOrder.items().size());

        OrderController.ItemResponse line = subOrder.items().get(0);
        assertEquals("offer-1", line.offerId());
        assertEquals("cpu-1", line.productId());
        assertEquals("Ryzen 5 7600", line.name());
        assertEquals(2, line.quantity());
        assertEquals(0, line.unitPriceArs().compareTo(new BigDecimal("100000")));
        assertEquals(0, line.subtotal().compareTo(new BigDecimal("200000")));
    }

    @Test
    void splitsOrderBySeller() {
        cart.set(new CartSnapshot("cart-1", List.of(
                item("offer-1", "cpu-1", "Ryzen 5 7600", "seller-1", "100000", 2),
                item("offer-2", "ram-1", "RAM 16GB", "seller-2", "50000", 1),
                item("offer-3", "gpu-1", "RTX 5070", "seller-1", "300000", 1)),
                new BigDecimal("550000")));
        catalog.put(offer("offer-1", "cpu-1", "Ryzen 5 7600", "seller-1", "100000", 5, true));
        catalog.put(offer("offer-2", "ram-1", "RAM 16GB", "seller-2", "50000", 5, true));
        catalog.put(offer("offer-3", "gpu-1", "RTX 5070", "seller-1", "300000", 5, true));

        OrderController.OrderResponse order = postOrder("ana@example.com").getBody();
        assertNotNull(order);
        assertEquals(2, order.subOrders().size());
        assertEquals(0, order.totalArs().compareTo(new BigDecimal("550000")));

        OrderController.SubOrderResponse first = subOrderOf(order, "seller-1");
        assertEquals(2, first.items().size());
        assertEquals(0, first.subtotalArs().compareTo(new BigDecimal("500000")));

        OrderController.SubOrderResponse second = subOrderOf(order, "seller-2");
        assertEquals(1, second.items().size());
        assertEquals(0, second.subtotalArs().compareTo(new BigDecimal("50000")));
    }

    @Test
    void rejectsCheckoutWhenPriceChanged() {
        cart.set(new CartSnapshot("cart-1", List.of(
                item("offer-1", "cpu-1", "Ryzen 5 7600", "seller-1", "100000", 1)),
                new BigDecimal("100000")));
        catalog.put(offer("offer-1", "cpu-1", "Ryzen 5 7600", "seller-1", "90000", 5, true));

        RawResponse response = postOrderRaw("ana@example.com");

        assertEquals(409, response.status());
        assertTrue(response.body().contains("\"type\":\"PRICE_CHANGED\""));
        assertTrue(response.body().contains("\"offerId\":\"offer-1\""));
        assertTrue(orders.findAll().isEmpty());
    }

    @Test
    void rejectsCheckoutWhenStockIsInsufficient() {
        cart.set(new CartSnapshot("cart-1", List.of(
                item("offer-1", "cpu-1", "Ryzen 5 7600", "seller-1", "100000", 3)),
                new BigDecimal("300000")));
        catalog.put(offer("offer-1", "cpu-1", "Ryzen 5 7600", "seller-1", "100000", 2, true));

        RawResponse response = postOrderRaw("ana@example.com");

        assertEquals(409, response.status());
        assertTrue(response.body().contains("\"type\":\"INSUFFICIENT_STOCK\""));
        assertTrue(response.body().contains("\"requested\":3"));
        assertTrue(response.body().contains("\"available\":2"));
        assertTrue(orders.findAll().isEmpty());
    }

    @Test
    void rejectsCheckoutWhenOfferIsUnavailable() {
        cart.set(new CartSnapshot("cart-1", List.of(
                item("offer-1", "cpu-1", "Ryzen 5 7600", "seller-1", "100000", 1)),
                new BigDecimal("100000")));
        catalog.put(offer("offer-1", "cpu-1", "Ryzen 5 7600", "seller-1", "100000", 0, false));

        RawResponse response = postOrderRaw("ana@example.com");

        assertEquals(409, response.status());
        assertTrue(response.body().contains("\"type\":\"UNAVAILABLE\""));
        assertTrue(orders.findAll().isEmpty());
    }

    @Test
    void rejectsEmptyCart() {
        RawResponse response = postOrderRaw("ana@example.com");

        assertEquals(400, response.status());
        assertTrue(orders.findAll().isEmpty());
    }

    @Test
    void rejectsCheckoutWithoutToken() {
        cart.set(new CartSnapshot("cart-1", List.of(
                item("offer-1", "cpu-1", "Ryzen 5 7600", "seller-1", "100000", 1)),
                new BigDecimal("100000")));
        catalog.put(offer("offer-1", "cpu-1", "Ryzen 5 7600", "seller-1", "100000", 5, true));

        RawResponse response = http.post()
                .uri("/api/v1/orders")
                .exchange((request, res) -> new RawResponse(res.getStatusCode().value(),
                        new String(res.getBody().readAllBytes(), StandardCharsets.UTF_8)));

        assertEquals(401, response.status());
        assertTrue(response.body().contains("\"status\":401"));
        assertTrue(response.body().contains("se requiere autenticación"));
        assertTrue(orders.findAll().isEmpty());
    }

    @Test
    void listsOnlyOwnOrdersNewestFirst() {
        cart.set(new CartSnapshot("cart-1", List.of(
                item("offer-1", "cpu-1", "Ryzen 5 7600", "seller-1", "100000", 1)),
                new BigDecimal("100000")));
        catalog.put(offer("offer-1", "cpu-1", "Ryzen 5 7600", "seller-1", "100000", 5, true));
        OrderController.OrderResponse first = postOrder("ana@example.com").getBody();

        cart.set(new CartSnapshot("cart-1", List.of(
                item("offer-2", "ram-1", "RAM 16GB", "seller-2", "50000", 1)),
                new BigDecimal("50000")));
        catalog.put(offer("offer-2", "ram-1", "RAM 16GB", "seller-2", "50000", 5, true));
        OrderController.OrderResponse second = postOrder("ana@example.com").getBody();

        cart.set(new CartSnapshot("cart-2", List.of(
                item("offer-3", "gpu-1", "RTX 5070", "seller-1", "300000", 1)),
                new BigDecimal("300000")));
        catalog.put(offer("offer-3", "gpu-1", "RTX 5070", "seller-1", "300000", 5, true));
        postOrder("beto@example.com");

        ResponseEntity<OrderController.OrderPageResponse> response = http.get()
                .uri("/api/v1/orders")
                .header("Authorization", "Bearer " + token("ana@example.com"))
                .retrieve().toEntity(OrderController.OrderPageResponse.class);

        assertEquals(200, response.getStatusCode().value());
        OrderController.OrderPageResponse history = response.getBody();
        assertNotNull(history);
        assertEquals(2, history.total());
        assertEquals(2, history.items().size());
        assertEquals(second.id(), history.items().get(0).id());
        assertEquals(first.id(), history.items().get(1).id());
    }

    @Test
    void paginatesOwnOrderHistory() {
        for (int i = 1; i <= 3; i++) {
            cart.set(new CartSnapshot("cart-" + i, List.of(
                    item("offer-" + i, "cpu-" + i, "CPU " + i, "seller-1", "100000", 1)),
                    new BigDecimal("100000")));
            catalog.put(offer("offer-" + i, "cpu-" + i, "CPU " + i, "seller-1", "100000", 5, true));
            postOrder("ana@example.com");
        }

        ResponseEntity<OrderController.OrderPageResponse> firstPage = http.get()
                .uri("/api/v1/orders?page=0&size=2")
                .header("Authorization", "Bearer " + token("ana@example.com"))
                .retrieve().toEntity(OrderController.OrderPageResponse.class);
        assertEquals(200, firstPage.getStatusCode().value());
        assertNotNull(firstPage.getBody());
        assertEquals(2, firstPage.getBody().items().size());
        assertEquals(3, firstPage.getBody().total());
        assertEquals(0, firstPage.getBody().page());
        assertEquals(2, firstPage.getBody().size());

        ResponseEntity<OrderController.OrderPageResponse> secondPage = http.get()
                .uri("/api/v1/orders?page=1&size=2")
                .header("Authorization", "Bearer " + token("ana@example.com"))
                .retrieve().toEntity(OrderController.OrderPageResponse.class);
        assertNotNull(secondPage.getBody());
        assertEquals(1, secondPage.getBody().items().size());
        assertEquals(3, secondPage.getBody().total());
        assertEquals(1, secondPage.getBody().page());
    }

    @Test
    void rejectsInvalidHistoryPagination() {
        assertEquals(400, historyStatus("?page=-1&size=20"));
        assertEquals(400, historyStatus("?page=0&size=0"));
        assertEquals(400, historyStatus("?page=0&size=101"));
    }

    @Test
    void clearsCartAfterCheckout() {
        createSingleSellerOrder();

        assertEquals(1, cart.clears);
    }

    @Test
    void replaysCheckoutWithSameIdempotencyKey() {
        cart.set(new CartSnapshot("cart-1", List.of(
                item("offer-1", "cpu-1", "Ryzen 5 7600", "seller-1", "100000", 1)),
                new BigDecimal("100000")));
        catalog.put(offer("offer-1", "cpu-1", "Ryzen 5 7600", "seller-1", "100000", 5, true));

        ResponseEntity<OrderController.OrderResponse> first = postOrderWithKey("ana@example.com",
                "checkout-1");
        ResponseEntity<OrderController.OrderResponse> replay = postOrderWithKey("ana@example.com",
                "checkout-1");

        assertEquals(201, first.getStatusCode().value());
        assertEquals(200, replay.getStatusCode().value());
        assertNotNull(first.getBody());
        assertNotNull(replay.getBody());
        assertEquals(first.getBody().id(), replay.getBody().id());
        assertEquals(1, orders.count());
        assertEquals(1, inventory.reservations.size());
    }

    @Test
    void rejectsIdempotencyKeyThatIsTooLong() {
        RawResponse response = postOrderRaw("ana@example.com", "x".repeat(101));

        assertEquals(400, response.status());
        assertTrue(orders.findAll().isEmpty());
    }

    @Test
    void returnsOrderDetailOnlyToItsOwner() {
        cart.set(new CartSnapshot("cart-1", List.of(
                item("offer-1", "cpu-1", "Ryzen 5 7600", "seller-1", "100000", 1)),
                new BigDecimal("100000")));
        catalog.put(offer("offer-1", "cpu-1", "Ryzen 5 7600", "seller-1", "100000", 5, true));
        OrderController.OrderResponse order = postOrder("ana@example.com").getBody();
        assertNotNull(order);

        ResponseEntity<OrderController.OrderResponse> own = http.get()
                .uri("/api/v1/orders/{id}", order.id())
                .header("Authorization", "Bearer " + token("ana@example.com"))
                .retrieve().toEntity(OrderController.OrderResponse.class);

        assertEquals(200, own.getStatusCode().value());
        assertNotNull(own.getBody());
        assertEquals(order.id(), own.getBody().id());
        assertEquals("ana@example.com", own.getBody().buyerEmail());

        assertEquals(403, getOrderRaw(order.id(), "beto@example.com").status());
        assertEquals(404, getOrderRaw("no-existe", "ana@example.com").status());
    }

    @Test
    void reservesStockOnCheckout() {
        OrderController.OrderResponse order = createSingleSellerOrder();
        assertNotNull(order);

        assertEquals(1, inventory.reservations.size());
        FakeInventory.Call call = inventory.reservations.get(0);
        assertEquals(order.id(), call.orderId());
        assertEquals(List.of(new ReservationItem("offer-1", 1)), call.items());
    }

    @Test
    void rejectsCheckoutWhenInventoryCannotReserve() {
        cart.set(new CartSnapshot("cart-1", List.of(
                item("offer-1", "cpu-1", "Ryzen 5 7600", "seller-1", "100000", 1)),
                new BigDecimal("100000")));
        catalog.put(offer("offer-1", "cpu-1", "Ryzen 5 7600", "seller-1", "100000", 5, true));
        inventory.failWith(List.of(Map.of(
                "offerId", "offer-1",
                "type", "INSUFFICIENT_STOCK",
                "requested", 1,
                "available", 0)));

        RawResponse response = postOrderRaw("ana@example.com");

        assertEquals(409, response.status());
        assertTrue(response.body().contains("\"type\":\"INSUFFICIENT_STOCK\""));
        assertTrue(orders.findAll().isEmpty());
        assertTrue(inventory.reservations.isEmpty());
    }

    @Test
    void marksOrderPaidFromInternalCallback() {
        OrderController.OrderResponse order = createSingleSellerOrder();
        assertNotNull(order);

        RawResponse response = postPaymentCallback(order.id(), internalApiKey);

        assertEquals(200, response.status());
        assertTrue(response.body().contains("\"status\":\"PAID\""));
        var stored = orders.findById(order.id()).orElseThrow();
        assertEquals(OrderStatus.PAID, stored.getStatus());
        assertTrue(stored.getSubOrders().stream()
                .allMatch(subOrder -> subOrder.getStatus() == OrderStatus.PAID));
    }

    @Test
    void rejectsPaymentCallbackWithInvalidKey() {
        OrderController.OrderResponse order = createSingleSellerOrder();
        assertNotNull(order);

        assertEquals(401, postPaymentCallback(order.id(), "otra-clave").status());
        assertEquals(401, postPaymentCallback(order.id(), null).status());
        assertEquals(OrderStatus.PENDING_PAYMENT,
                orders.findById(order.id()).orElseThrow().getStatus());
    }

    @Test
    void paymentCallbackIsIdempotent() {
        OrderController.OrderResponse order = createSingleSellerOrder();
        assertNotNull(order);

        assertEquals(200, postPaymentCallback(order.id(), internalApiKey).status());
        assertEquals(200, postPaymentCallback(order.id(), internalApiKey).status());
        assertEquals(OrderStatus.PAID, orders.findById(order.id()).orElseThrow().getStatus());
    }

    @Test
    void rejectsPaymentCallbackForMissingOrder() {
        assertEquals(404, postPaymentCallback("no-existe", internalApiKey).status());
    }

    @Test
    void cancelsOrderFromInternalCallback() {
        OrderController.OrderResponse order = createSingleSellerOrder();
        assertNotNull(order);

        RawResponse response = postInternal("/api/v1/orders/{id}/cancel", order.id(), internalApiKey);

        assertEquals(200, response.status());
        assertTrue(response.body().contains("\"status\":\"CANCELLED\""));
        var stored = orders.findById(order.id()).orElseThrow();
        assertEquals(OrderStatus.CANCELLED, stored.getStatus());
        assertTrue(stored.getSubOrders().stream()
                .allMatch(subOrder -> subOrder.getStatus() == OrderStatus.CANCELLED));
    }

    @Test
    void cancelCallbackIsIdempotent() {
        OrderController.OrderResponse order = createSingleSellerOrder();
        assertNotNull(order);

        assertEquals(200, postInternal("/api/v1/orders/{id}/cancel", order.id(), internalApiKey).status());
        assertEquals(200, postInternal("/api/v1/orders/{id}/cancel", order.id(), internalApiKey).status());
        assertEquals(OrderStatus.CANCELLED, orders.findById(order.id()).orElseThrow().getStatus());
    }

    @Test
    void rejectsCancelCallbackWithInvalidKey() {
        OrderController.OrderResponse order = createSingleSellerOrder();
        assertNotNull(order);

        assertEquals(401, postInternal("/api/v1/orders/{id}/cancel", order.id(), "otra-clave").status());
        assertEquals(OrderStatus.PENDING_PAYMENT, orders.findById(order.id()).orElseThrow().getStatus());
    }

    @Test
    void rejectsCancelCallbackForPaidOrder() {
        OrderController.OrderResponse order = createSingleSellerOrder();
        assertNotNull(order);
        postInternal("/api/v1/orders/{id}/payment", order.id(), internalApiKey);

        assertEquals(409, postInternal("/api/v1/orders/{id}/cancel", order.id(), internalApiKey).status());
        assertEquals(OrderStatus.PAID, orders.findById(order.id()).orElseThrow().getStatus());
    }

    @Test
    void returnsSubOrderToInternalClientOnly() {
        OrderController.OrderResponse order = createSingleSellerOrder();
        assertNotNull(order);
        postInternal("/api/v1/orders/{id}/payment", order.id(), internalApiKey);
        String subOrderId = subOrderOf(order, "seller-1").id();

        RawResponse response = getInternal("/api/v1/orders/sub-orders/{id}", subOrderId, internalApiKey);

        assertEquals(200, response.status());
        assertTrue(response.body().contains("\"orderId\":\"" + order.id() + "\""));
        assertTrue(response.body().contains("\"buyerEmail\":\"ana@example.com\""));
        assertTrue(response.body().contains("\"sellerId\":\"seller-1\""));
        assertTrue(response.body().contains("\"status\":\"PAID\""));
        assertEquals(401, getInternal("/api/v1/orders/sub-orders/{id}", subOrderId, "otra-clave").status());
        assertEquals(404, getInternal("/api/v1/orders/sub-orders/{id}", "no-existe", internalApiKey).status());
    }

    @Test
    void movesSubOrderThroughLifecycleAndKeepsOrderInSync() {
        OrderController.OrderResponse order = createSingleSellerOrder();
        assertNotNull(order);
        postInternal("/api/v1/orders/{id}/payment", order.id(), internalApiKey);
        String subOrderId = subOrderOf(order, "seller-1").id();

        RawResponse preparing = patchSubOrderStatus(subOrderId, "PREPARING", internalApiKey);
        assertEquals(200, preparing.status());
        assertTrue(preparing.body().contains("\"status\":\"PREPARING\""));
        assertEquals(OrderStatus.PREPARING, orders.findById(order.id()).orElseThrow().getStatus());

        RawResponse shipped = patchSubOrderStatus(subOrderId, "SHIPPED", internalApiKey);
        assertEquals(200, shipped.status());
        assertTrue(shipped.body().contains("\"status\":\"SHIPPED\""));
        assertEquals(OrderStatus.SHIPPED, orders.findById(order.id()).orElseThrow().getStatus());

        RawResponse delivered = patchSubOrderStatus(subOrderId, "DELIVERED", internalApiKey);
        assertEquals(200, delivered.status());
        assertTrue(delivered.body().contains("\"status\":\"DELIVERED\""));
        assertEquals(OrderStatus.DELIVERED, orders.findById(order.id()).orElseThrow().getStatus());

        RawResponse repeated = patchSubOrderStatus(subOrderId, "DELIVERED", internalApiKey);
        assertEquals(200, repeated.status());
        assertEquals(OrderStatus.DELIVERED, orders.findById(order.id()).orElseThrow().getStatus());
    }

    @Test
    void rejectsInvalidSubOrderTransition() {
        OrderController.OrderResponse order = createSingleSellerOrder();
        assertNotNull(order);
        postInternal("/api/v1/orders/{id}/payment", order.id(), internalApiKey);
        String subOrderId = subOrderOf(order, "seller-1").id();

        assertEquals(409, patchSubOrderStatus(subOrderId, "SHIPPED", internalApiKey).status());
        assertEquals(400, patchSubOrderStatus(subOrderId, "CUALQUIERA", internalApiKey).status());
        assertEquals(401, patchSubOrderStatus(subOrderId, "PREPARING", "otra-clave").status());
        assertEquals(OrderStatus.PAID, orders.findById(order.id()).orElseThrow().getStatus());
    }

    @Test
    void allowsPickupSubOrderToBeDeliveredWithoutShippedStep() {
        OrderController.OrderResponse order = createSingleSellerOrder();
        assertNotNull(order);
        postInternal("/api/v1/orders/{id}/payment", order.id(), internalApiKey);
        String subOrderId = subOrderOf(order, "seller-1").id();

        assertEquals(200, patchSubOrderStatus(subOrderId, "PREPARING", internalApiKey).status());
        RawResponse delivered = patchSubOrderStatus(subOrderId, "DELIVERED", internalApiKey);
        assertEquals(200, delivered.status());
        assertTrue(delivered.body().contains("\"status\":\"DELIVERED\""));
        assertEquals(OrderStatus.DELIVERED, orders.findById(order.id()).orElseThrow().getStatus());
    }

    @Test
    void verifiesDeliveredPurchaseForInternalClient() {
        OrderController.OrderResponse order = createSingleSellerOrder();
        assertNotNull(order);
        postInternal("/api/v1/orders/{id}/payment", order.id(), internalApiKey);
        String subOrderId = subOrderOf(order, "seller-1").id();
        patchSubOrderStatus(subOrderId, "PREPARING", internalApiKey);
        patchSubOrderStatus(subOrderId, "SHIPPED", internalApiKey);
        patchSubOrderStatus(subOrderId, "DELIVERED", internalApiKey);

        RawResponse response = getVerifiedPurchase("ana@example.com", "cpu-1", internalApiKey);

        assertEquals(200, response.status());
        assertTrue(response.body().contains("\"verified\":true"));
        assertTrue(response.body().contains("\"orderId\":\"" + order.id() + "\""));
        assertTrue(response.body().contains("\"subOrderId\":\"" + subOrderId + "\""));
    }

    @Test
    void doesNotVerifyUndeliveredOrDifferentProduct() {
        OrderController.OrderResponse order = createSingleSellerOrder();
        assertNotNull(order);
        postInternal("/api/v1/orders/{id}/payment", order.id(), internalApiKey);

        RawResponse pending = getVerifiedPurchase("ana@example.com", "cpu-1", internalApiKey);
        assertEquals(200, pending.status());
        assertTrue(pending.body().contains("\"verified\":false"));

        String subOrderId = subOrderOf(order, "seller-1").id();
        patchSubOrderStatus(subOrderId, "PREPARING", internalApiKey);
        patchSubOrderStatus(subOrderId, "SHIPPED", internalApiKey);
        patchSubOrderStatus(subOrderId, "DELIVERED", internalApiKey);

        RawResponse wrongProduct = getVerifiedPurchase("ana@example.com", "cpu-999", internalApiKey);
        assertTrue(wrongProduct.body().contains("\"verified\":false"));

        RawResponse wrongBuyer = getVerifiedPurchase("otro@example.com", "cpu-1", internalApiKey);
        assertTrue(wrongBuyer.body().contains("\"verified\":false"));
    }

    @Test
    void rejectsVerifiedPurchaseWithInvalidKey() {
        assertEquals(401, getVerifiedPurchase("ana@example.com", "cpu-1", "otra-clave").status());
        assertEquals(401, getVerifiedPurchase("ana@example.com", "cpu-1", null).status());
        assertEquals(400, getVerifiedPurchase("ana@example.com", "cpu 1", internalApiKey).status());
        assertEquals(400, getVerifiedPurchase("ana@example.com", "p".repeat(129), internalApiKey).status());
        assertEquals(400, getVerifiedPurchase("a".repeat(255) + "@example.com", "cpu-1",
                internalApiKey).status());
    }

    @Test
    void rejectsInvalidBearerEvenOnPublicRoutes() {
        int status = http.get()
                .uri("/api/v1/orders/sub-orders/{id}", "sub-1")
                .header("Authorization", "Bearer no-es-un-jwt")
                .exchange((request, response) -> response.getStatusCode().value());

        assertEquals(401, status);
    }

    @Test
    void returnsFullOrderToInternalClient() {
        OrderController.OrderResponse order = createSingleSellerOrder();
        assertNotNull(order);

        RawResponse response = getInternal("/api/v1/orders/internal/{id}", order.id(), internalApiKey);

        assertEquals(200, response.status());
        assertTrue(response.body().contains("\"buyerEmail\":\"ana@example.com\""));
        assertTrue(response.body().contains("\"status\":\"PENDING_PAYMENT\""));
        assertTrue(response.body().contains("\"sellerId\":\"seller-1\""));
        assertTrue(response.body().contains("\"productId\":\"cpu-1\""));
        assertEquals(401, getInternal("/api/v1/orders/internal/{id}", order.id(), "otra-clave").status());
        assertEquals(404, getInternal("/api/v1/orders/internal/{id}", "no-existe", internalApiKey).status());
        assertEquals(400, getInternal("/api/v1/orders/internal/{id}", "no existe", internalApiKey).status());
    }

    @Test
    void reportsOrdersWithinRangeForInternalClient() {
        Instant base = Instant.parse("2026-01-10T12:00:00Z");
        orders.save(orderWith("order-in", base, OrderStatus.PAID));
        orders.save(orderWith("order-out", base.plusSeconds(60L * 60 * 24 * 40), OrderStatus.PAID));

        RawResponse response = getReport(base.minusSeconds(3600), base.plusSeconds(3600),
                internalApiKey);

        assertEquals(200, response.status());
        assertTrue(response.body().contains("\"id\":\"order-in\""));
        assertFalse(response.body().contains("\"id\":\"order-out\""));
        assertEquals(401, getReport(base.minusSeconds(3600), base.plusSeconds(3600),
                "otra-clave").status());
        assertEquals(400, getReport(base.plusSeconds(3600), base, internalApiKey).status());
    }

    @Test
    void updatesGlobalOrderOnlyWhenAllSubOrdersAreDelivered() {
        cart.set(new CartSnapshot("cart-1", List.of(
                item("offer-1", "cpu-1", "Ryzen 5 7600", "seller-1", "100000", 1),
                item("offer-2", "ram-1", "RAM 16GB", "seller-2", "50000", 1)),
                new BigDecimal("150000")));
        catalog.put(offer("offer-1", "cpu-1", "Ryzen 5 7600", "seller-1", "100000", 5, true));
        catalog.put(offer("offer-2", "ram-1", "RAM 16GB", "seller-2", "50000", 5, true));
        OrderController.OrderResponse order = postOrder("ana@example.com").getBody();
        assertNotNull(order);
        postInternal("/api/v1/orders/{id}/payment", order.id(), internalApiKey);
        String first = subOrderOf(order, "seller-1").id();
        String second = subOrderOf(order, "seller-2").id();

        patchSubOrderStatus(first, "PREPARING", internalApiKey);
        patchSubOrderStatus(first, "SHIPPED", internalApiKey);
        patchSubOrderStatus(first, "DELIVERED", internalApiKey);

        var stored = orders.findById(order.id()).orElseThrow();
        assertEquals(OrderStatus.PREPARING, stored.getStatus());

        patchSubOrderStatus(second, "PREPARING", internalApiKey);
        patchSubOrderStatus(second, "SHIPPED", internalApiKey);
        assertEquals(OrderStatus.SHIPPED, orders.findById(order.id()).orElseThrow().getStatus());

        patchSubOrderStatus(second, "DELIVERED", internalApiKey);
        assertEquals(OrderStatus.DELIVERED, orders.findById(order.id()).orElseThrow().getStatus());
    }

    @Test
    void recordsDeliveredAtAndStatusHistoryAcrossLifecycle() {
        OrderController.OrderResponse order = createSingleSellerOrder();
        assertNotNull(order);
        String subOrderId = subOrderOf(order, "seller-1").id();
        postInternal("/api/v1/orders/{id}/payment", order.id(), internalApiKey);
        patchSubOrderStatus(subOrderId, "PREPARING", internalApiKey);
        patchSubOrderStatus(subOrderId, "SHIPPED", internalApiKey);
        patchSubOrderStatus(subOrderId, "DELIVERED", internalApiKey);

        OrderController.OrderResponse detail = getOrderAs(order.id(), "ana@example.com");
        OrderController.SubOrderResponse subOrder = subOrderOf(detail, "seller-1");
        assertNotNull(subOrder.deliveredAt());
        assertEquals(List.of("PENDING_PAYMENT", "PAID", "PREPARING", "SHIPPED", "DELIVERED"),
                subOrder.history().stream().map(OrderController.StatusHistoryResponse::status).toList());
        assertEquals("checkout", subOrder.history().get(0).note());
        assertEquals("payment-approved", subOrder.history().get(1).note());
        assertEquals("shipping", subOrder.history().get(2).note());
        assertNotNull(subOrder.history().get(0).changedAt());
    }

    @Test
    void createsReturnWithinWindowAndExposesOwnership() {
        DeliveredOrder delivered = deliverSingleSellerOrder();
        String orderId = delivered.orderId();
        String subOrderId = delivered.subOrderId();

        RawResponse created = postCreateReturn(orderId, subOrderId, "ana@example.com", "No era lo esperado");

        assertEquals(201, created.status());
        assertTrue(created.body().contains("\"status\":\"PENDING\""));
        assertTrue(created.body().contains("\"reason\":\"No era lo esperado\""));
        assertTrue(created.body().contains("\"subOrderId\":\"" + subOrderId + "\""));
        String returnId = extractId(created.body());
        assertNotNull(returnId);

        OrderController.OrderResponse detail = getOrderAs(orderId, "ana@example.com");
        assertEquals("RETURN_REQUESTED", detail.status());
        assertEquals("RETURN_REQUESTED", subOrderOf(detail, "seller-1").status());
        assertEquals(List.of("PENDING_PAYMENT", "PAID", "PREPARING", "SHIPPED", "DELIVERED",
                        "RETURN_REQUESTED"),
                subOrderOf(detail, "seller-1").history().stream()
                        .map(OrderController.StatusHistoryResponse::status).toList());

        RawResponse mine = getReturns("ana@example.com");
        assertEquals(200, mine.status());
        assertTrue(mine.body().contains("\"id\":\"" + returnId + "\""));
        assertEquals(200, getReturn(returnId, "ana@example.com").status());
        assertEquals(403, getReturn(returnId, "beto@example.com").status());
        assertTrue(getReturns("beto@example.com").body().equals("[]"));
    }

    @Test
    void approvesReturnAndMarksSubOrderRefunded() {
        DeliveredOrder delivered = deliverSingleSellerOrder();
        String returnId = createPendingReturn(delivered.orderId(), delivered.subOrderId());

        RawResponse approved = postResolveReturn(returnId, "approve", "admin@example.com", "Aprobada",
                "ADMIN");

        assertEquals(200, approved.status());
        assertTrue(approved.body().contains("\"status\":\"REFUNDED\""));
        assertTrue(approved.body().contains("\"resolutionNote\":\"Aprobada\""));
        assertTrue(approved.body().contains("\"resolvedAt\":"));

        OrderController.OrderResponse detail = getOrderAs(delivered.orderId(), "ana@example.com");
        assertEquals("REFUNDED", detail.status());
        assertEquals("REFUNDED", subOrderOf(detail, "seller-1").status());
        assertEquals("REFUNDED", subOrderOf(detail, "seller-1").history().getLast().status());
        assertEquals(200, postResolveReturn(returnId, "approve", "admin@example.com", null,
                "ADMIN").status());
    }

    @Test
    void rejectsReturnAndRestoresDeliveredAllowingANewRequest() {
        DeliveredOrder delivered = deliverSingleSellerOrder();
        String orderId = delivered.orderId();
        String subOrderId = delivered.subOrderId();
        Instant deliveredAt = orders.findById(orderId).orElseThrow().getSubOrders().get(0).getDeliveredAt();
        String returnId = createPendingReturn(orderId, subOrderId);

        RawResponse rejected = postResolveReturn(returnId, "reject", "soporte@example.com",
                "Fuera de política", "SUPPORT");

        assertEquals(200, rejected.status());
        assertTrue(rejected.body().contains("\"status\":\"REJECTED\""));
        assertTrue(rejected.body().contains("\"resolutionNote\":\"Fuera de política\""));
        OrderController.OrderResponse detail = getOrderAs(orderId, "ana@example.com");
        assertEquals("DELIVERED", detail.status());
        assertEquals("DELIVERED", subOrderOf(detail, "seller-1").status());
        assertEquals(deliveredAt, subOrderOf(detail, "seller-1").deliveredAt());
        assertEquals(List.of("PENDING_PAYMENT", "PAID", "PREPARING", "SHIPPED", "DELIVERED",
                        "RETURN_REQUESTED", "DELIVERED"),
                subOrderOf(detail, "seller-1").history().stream()
                .map(OrderController.StatusHistoryResponse::status).toList());
        assertEquals(200, postResolveReturn(returnId, "reject", "soporte@example.com", null,
                "SUPPORT").status());

        RawResponse second = postCreateReturn(orderId, subOrderId, "ana@example.com", "Nuevo motivo");
        assertEquals(201, second.status());
        assertFalse(returnId.equals(extractId(second.body())));
    }

    @Test
    void enforcesReturnWindowFromDeliveredAt() {
        DeliveredOrder delivered = deliverSingleSellerOrder();
        String orderId = delivered.orderId();
        String subOrderId = delivered.subOrderId();
        backdateDelivery(orderId, subOrderId, Duration.ofDays(11));

        RawResponse expired = postCreateReturn(orderId, subOrderId, "ana@example.com", "Muy tarde");

        assertEquals(409, expired.status());
        assertTrue(expired.body().contains("ventana de devolución venció"));
        assertTrue(returns.findAll().isEmpty());

        backdateDelivery(orderId, subOrderId, Duration.ofDays(9));
        assertEquals(201,
                postCreateReturn(orderId, subOrderId, "ana@example.com", "Dentro de ventana").status());
    }

    @Test
    void rejectsDuplicateOpenReturnForSameSubOrder() {
        DeliveredOrder delivered = deliverSingleSellerOrder();
        createPendingReturn(delivered.orderId(), delivered.subOrderId());

        RawResponse duplicate = postCreateReturn(delivered.orderId(), delivered.subOrderId(),
                "ana@example.com", "Otro motivo");

        assertEquals(409, duplicate.status());
        assertTrue(duplicate.body().contains("ya existe una solicitud de devolución abierta"));
        assertEquals(1, returns.count());
    }

    @Test
    void rejectsReturnForUndeliveredSubOrder() {
        OrderController.OrderResponse order = createSingleSellerOrder();
        assertNotNull(order);
        String subOrderId = subOrderOf(order, "seller-1").id();
        postInternal("/api/v1/orders/{id}/payment", order.id(), internalApiKey);
        patchSubOrderStatus(subOrderId, "PREPARING", internalApiKey);

        assertEquals(409, postCreateReturn(order.id(), subOrderId, "ana@example.com", "Motivo").status());
        assertTrue(returns.findAll().isEmpty());
    }

    @Test
    void enforcesBuyerOwnershipWhenCreatingAndReadingReturns() {
        DeliveredOrder delivered = deliverSingleSellerOrder();

        assertEquals(403, postCreateReturn(delivered.orderId(), delivered.subOrderId(),
                "beto@example.com", "Ajena").status());
        String orderId = delivered.orderId();
        String subOrderId = delivered.subOrderId();
        String returnId = createPendingReturn(orderId, subOrderId);

        assertEquals(403, postResolveReturn(returnId, "approve", "ana@example.com", null, "BUYER").status());
        assertEquals(403, postResolveReturn(returnId, "reject", "vendedor@example.com", null, "SELLER").status());
        assertEquals(401, postResolveReturn(returnId, "approve", null, null, null).status());
        assertEquals(404, getReturn("no-existe", "ana@example.com").status());
        assertEquals(200, getReturn(returnId, "admin@example.com", "ADMIN").status());
        assertEquals(ReturnStatus.PENDING, returns.findById(returnId).orElseThrow().getStatus());
    }

    @Test
    void validatesReturnInputAndMissingResources() {
        DeliveredOrder delivered = deliverSingleSellerOrder();
        String orderId = delivered.orderId();
        String subOrderId = delivered.subOrderId();

        assertEquals(400, postCreateReturn(orderId, subOrderId, "ana@example.com", "   ").status());
        assertEquals(400, postCreateReturn(orderId, subOrderId, "ana@example.com", "x".repeat(501)).status());
        assertEquals(404, postCreateReturn("no-existe", subOrderId, "ana@example.com", "Motivo").status());
        assertEquals(404, postCreateReturn(orderId, "no-existe", "ana@example.com", "Motivo").status());

        String returnId = createPendingReturn(orderId, subOrderId);
        assertEquals(400, postResolveReturn(returnId, "approve", "admin@example.com", "x".repeat(501),
                "ADMIN").status());
        assertEquals(404, postResolveReturn("no-existe", "approve", "admin@example.com", null,
                "ADMIN").status());
        assertEquals(200, postResolveReturn(returnId, "approve", "admin@example.com", null,
                "ADMIN").status());
        assertEquals(409, postResolveReturn(returnId, "reject", "admin@example.com", null,
                "ADMIN").status());
    }

    @Test
    void partialRefundDoesNotRegressGlobalOrderStatus() {
        cart.set(new CartSnapshot("cart-1", List.of(
                item("offer-1", "cpu-1", "Ryzen 5 7600", "seller-1", "100000", 1),
                item("offer-2", "ram-1", "RAM 16GB", "seller-2", "50000", 1)),
                new BigDecimal("150000")));
        catalog.put(offer("offer-1", "cpu-1", "Ryzen 5 7600", "seller-1", "100000", 5, true));
        catalog.put(offer("offer-2", "ram-1", "RAM 16GB", "seller-2", "50000", 5, true));
        OrderController.OrderResponse created = postOrder("ana@example.com").getBody();
        assertNotNull(created);
        String first = subOrderOf(created, "seller-1").id();
        String second = subOrderOf(created, "seller-2").id();
        postInternal("/api/v1/orders/{id}/payment", created.id(), internalApiKey);
        payments.defaultApprovedPayment(created.id());
        for (String subOrderId : List.of(first, second)) {
            patchSubOrderStatus(subOrderId, "PREPARING", internalApiKey);
            patchSubOrderStatus(subOrderId, "SHIPPED", internalApiKey);
            patchSubOrderStatus(subOrderId, "DELIVERED", internalApiKey);
        }

        String returnId = createPendingReturn(created.id(), first);
        assertEquals(200, postResolveReturn(returnId, "approve", "admin@example.com", null,
                "ADMIN").status());

        OrderController.OrderResponse detail = getOrderAs(created.id(), "ana@example.com");
        assertEquals("DELIVERED", detail.status());
        assertEquals("REFUNDED", subOrderOf(detail, "seller-1").status());
        assertEquals("DELIVERED", subOrderOf(detail, "seller-2").status());
        assertTrue(getVerifiedPurchase("ana@example.com", "cpu-1", internalApiKey).body()
                .contains("\"verified\":false"));
        assertTrue(getVerifiedPurchase("ana@example.com", "ram-1", internalApiKey).body()
                .contains("\"verified\":true"));
    }

    @Test
    void acceptsLegacyRoleClaimForReturnResolution() {
        DeliveredOrder delivered = deliverSingleSellerOrder();
        String returnId = createPendingReturn(delivered.orderId(), delivered.subOrderId());

        assertEquals(200, postResolveReturn(returnId, "approve", "admin@example.com", null,
                "LEGACY_ADMIN").status());
    }

    @Test
    void approvesReturnThroughPaymentServiceAndConfirmsRefundWithIdempotency() {
        DeliveredOrder delivered = deliverSingleSellerOrder();
        String returnId = createPendingReturn(delivered.orderId(), delivered.subOrderId());

        RawResponse approved = postResolveReturn(returnId, "approve", "soporte@example.com",
                "Aprobada", "SUPPORT");

        assertEquals(200, approved.status(), approved.body());
        assertTrue(approved.body().contains("\"status\":\"REFUNDED\""));
        assertTrue(approved.body().contains("\"refundId\":\"reemb-" + returnId + "\""));
        assertTrue(approved.body().contains("\"resolutionNote\":\"Aprobada\""));
        assertTrue(approved.body().contains("\"refundAmountArs\":100000"));
        assertEquals(1, payments.created.size());
        var refundRequest = payments.created.get(0);
        assertEquals("pay-" + delivered.orderId(), refundRequest.paymentId());
        assertEquals(returnId, refundRequest.returnId());
        assertEquals(returnId, refundRequest.idempotencyKey());
        assertEquals("soporte@example.com", refundRequest.requestedBy());
        assertEquals(0, refundRequest.amountArs().compareTo(new BigDecimal("100000")));
        assertEquals("Producto dañado", refundRequest.reason());

        OrderController.OrderResponse detail = getOrderAs(delivered.orderId(), "ana@example.com");
        assertEquals("REFUNDED", detail.status());
        assertEquals("REFUNDED", subOrderOf(detail, "seller-1").status());
        assertEquals(List.of("PENDING_PAYMENT", "PAID", "PREPARING", "SHIPPED", "DELIVERED",
                        "RETURN_REQUESTED", "REFUND_PENDING", "REFUNDED"),
                subOrderOf(detail, "seller-1").history().stream()
                        .map(OrderController.StatusHistoryResponse::status).toList());

        assertEquals(200, postResolveReturn(returnId, "approve", "admin@example.com", null,
                "ADMIN").status());
        assertEquals(1, payments.created.size());
    }

    @Test
    void keepsReturnRefundPendingWhenProviderFailsAndRetriesUntilConfirmed() {
        DeliveredOrder delivered = deliverSingleSellerOrder();
        String returnId = createPendingReturn(delivered.orderId(), delivered.subOrderId());
        payments.refundOutcome("FAILED", "proveedor caído");

        RawResponse approved = postResolveReturn(returnId, "approve", "admin@example.com", null,
                "ADMIN");

        assertEquals(200, approved.status(), approved.body());
        assertTrue(approved.body().contains("\"status\":\"REFUND_PENDING\""));
        assertTrue(approved.body().contains("\"refundId\":\"reemb-" + returnId + "\""));
        assertTrue(approved.body().contains("proveedor caído"));
        assertEquals(ReturnStatus.REFUND_PENDING,
                returns.findById(returnId).orElseThrow().getStatus());
        assertEquals("REFUND_PENDING", getOrderAs(delivered.orderId(), "ana@example.com").status());
        assertEquals(1, payments.created.size());
        assertEquals(0, payments.retried.size());

        assertEquals(401, postRetryRefunds(null).status());
        assertEquals(401, postRetryRefunds("clave-mala").status());
        payments.refundOutcome("REFUNDED", null);
        assertEquals(200, postRetryRefunds(internalApiKey).status());

        RawResponse confirmed = getReturn(returnId, "admin@example.com", "ADMIN");
        assertTrue(confirmed.body().contains("\"status\":\"REFUNDED\""));
        assertEquals("REFUNDED", getOrderAs(delivered.orderId(), "ana@example.com").status());
        assertEquals(List.of("reemb-" + returnId), payments.retried);

        assertEquals(200, postRetryRefunds(internalApiKey).status());
        assertEquals(1, payments.retried.size());
        assertEquals("refund-confirmed:" + returnId,
                getOrderAs(delivered.orderId(), "ana@example.com").subOrders().get(0)
                        .history().getLast().note());
    }

    @Test
    void keepsReturnPendingWhenPaymentServiceIsUnavailableAndRecoversOnRetry() {
        DeliveredOrder delivered = deliverSingleSellerOrder();
        String returnId = createPendingReturn(delivered.orderId(), delivered.subOrderId());
        payments.failWith(new PaymentClientException(503, "payment-service caído"));

        RawResponse approved = postResolveReturn(returnId, "approve", "admin@example.com", null,
                "ADMIN");

        assertEquals(200, approved.status(), approved.body());
        assertTrue(approved.body().contains("\"status\":\"REFUND_PENDING\""));
        assertTrue(approved.body().contains("payment-service caído"));
        assertEquals(0, payments.created.size());
        assertEquals("REFUND_PENDING", getOrderAs(delivered.orderId(), "ana@example.com").status());

        payments.failWith(null);
        assertEquals(200, postRetryRefunds(internalApiKey).status());
        assertTrue(getReturn(returnId, "admin@example.com", "ADMIN").body()
                .contains("\"status\":\"REFUNDED\""));
        assertEquals(1, payments.created.size());
        assertEquals(returnId, payments.created.get(0).idempotencyKey());
    }

    @Test
    void waitsForApprovedPaymentBeforeRefundingAndDoesNotRestock() {
        DeliveredOrder delivered = deliverSingleSellerOrder();
        String returnId = createPendingReturn(delivered.orderId(), delivered.subOrderId());
        payments.putPayment(delivered.orderId(), "PENDING", new BigDecimal("100000"));

        RawResponse approved = postResolveReturn(returnId, "approve", "admin@example.com", null,
                "ADMIN");

        assertEquals(200, approved.status(), approved.body());
        assertTrue(approved.body().contains("\"status\":\"REFUND_PENDING\""));
        assertTrue(approved.body().contains("el pago de la orden no está aprobado"));
        assertEquals(0, payments.created.size());
        assertEquals(1, inventory.reservations.size());

        payments.putPayment(delivered.orderId(), "APPROVED", new BigDecimal("100000"));
        assertEquals(200, postRetryRefunds(internalApiKey).status());
        assertTrue(getReturn(returnId, "admin@example.com", "ADMIN").body()
                .contains("\"status\":\"REFUNDED\""));
        assertEquals(1, inventory.reservations.size());
    }

    @Test
    void partialRefundPendingKeepsGlobalOrderPendingUntilProviderConfirms() {
        cart.set(new CartSnapshot("cart-1", List.of(
                item("offer-1", "cpu-1", "Ryzen 5 7600", "seller-1", "100000", 1),
                item("offer-2", "ram-1", "RAM 16GB", "seller-2", "50000", 1)),
                new BigDecimal("150000")));
        catalog.put(offer("offer-1", "cpu-1", "Ryzen 5 7600", "seller-1", "100000", 5, true));
        catalog.put(offer("offer-2", "ram-1", "RAM 16GB", "seller-2", "50000", 5, true));
        OrderController.OrderResponse created = postOrder("ana@example.com").getBody();
        assertNotNull(created);
        String first = subOrderOf(created, "seller-1").id();
        String second = subOrderOf(created, "seller-2").id();
        postInternal("/api/v1/orders/{id}/payment", created.id(), internalApiKey);
        payments.putPayment(created.id(), "APPROVED", new BigDecimal("150000"));
        for (String subOrderId : List.of(first, second)) {
            patchSubOrderStatus(subOrderId, "PREPARING", internalApiKey);
            patchSubOrderStatus(subOrderId, "SHIPPED", internalApiKey);
            patchSubOrderStatus(subOrderId, "DELIVERED", internalApiKey);
        }

        String returnId = createPendingReturn(created.id(), first);
        payments.refundOutcome("FAILED", "sin conexión");
        assertEquals(200, postResolveReturn(returnId, "approve", "admin@example.com", null,
                "ADMIN").status());
        OrderController.OrderResponse pending = getOrderAs(created.id(), "ana@example.com");
        assertEquals("REFUND_PENDING", pending.status());
        assertEquals("REFUND_PENDING", subOrderOf(pending, "seller-1").status());
        assertEquals("DELIVERED", subOrderOf(pending, "seller-2").status());
        assertEquals(0, payments.created.get(0).amountArs().compareTo(new BigDecimal("100000")));

        payments.refundOutcome("REFUNDED", null);
        assertEquals(200, postRetryRefunds(internalApiKey).status());
        OrderController.OrderResponse resolved = getOrderAs(created.id(), "ana@example.com");
        assertEquals("DELIVERED", resolved.status());
        assertEquals("REFUNDED", subOrderOf(resolved, "seller-1").status());
        assertEquals("DELIVERED", subOrderOf(resolved, "seller-2").status());
    }

    private RawResponse postRetryRefunds(String apiKey) {
        var spec = http.post().uri("/api/v1/orders/internal/returns/refunds/retry");
        if (apiKey != null) {
            spec = spec.header("X-Internal-Api-Key", apiKey);
        }
        return spec.exchange((request, response) -> new RawResponse(response.getStatusCode().value(),
                new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8)));
    }

    record DeliveredOrder(String orderId, String subOrderId) {
    }

    private DeliveredOrder deliverSingleSellerOrder() {
        OrderController.OrderResponse order = createSingleSellerOrder();
        assertNotNull(order);
        String subOrderId = subOrderOf(order, "seller-1").id();
        postInternal("/api/v1/orders/{id}/payment", order.id(), internalApiKey);
        payments.defaultApprovedPayment(order.id());
        patchSubOrderStatus(subOrderId, "PREPARING", internalApiKey);
        patchSubOrderStatus(subOrderId, "SHIPPED", internalApiKey);
        patchSubOrderStatus(subOrderId, "DELIVERED", internalApiKey);
        return new DeliveredOrder(order.id(), subOrderId);
    }

    private void backdateDelivery(String orderId, String subOrderId, Duration age) {
        Order order = orders.findById(orderId).orElseThrow();
        order.getSubOrders().stream()
                .filter(subOrder -> subOrder.getId().equals(subOrderId))
                .findFirst().orElseThrow()
                .markDelivered(Instant.now().minus(age));
        orders.save(order);
    }

    private String createPendingReturn(String orderId, String subOrderId) {
        RawResponse response = postCreateReturn(orderId, subOrderId, "ana@example.com", "Producto dañado");
        assertEquals(201, response.status(), response.body());
        String id = extractId(response.body());
        assertNotNull(id);
        return id;
    }

    private String extractId(String body) {
        var matcher = java.util.regex.Pattern.compile("\"id\":\"([^\"]+)\"").matcher(body);
        return matcher.find() ? matcher.group(1) : null;
    }

    private OrderController.OrderResponse getOrderAs(String orderId, String email) {
        ResponseEntity<OrderController.OrderResponse> response = http.get()
                .uri("/api/v1/orders/{id}", orderId)
                .header("Authorization", "Bearer " + token(email))
                .retrieve().toEntity(OrderController.OrderResponse.class);
        assertEquals(200, response.getStatusCode().value());
        return response.getBody();
    }

    private RawResponse postCreateReturn(String orderId, String subOrderId, String email, String reason) {
        var spec = http.post()
                .uri("/api/v1/orders/{orderId}/sub-orders/{subOrderId}/returns", orderId, subOrderId)
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .body("{\"reason\":\"" + reason + "\"}");
        if (email != null) {
            spec = spec.header("Authorization", "Bearer " + token(email));
        }
        return spec.exchange((request, response) -> new RawResponse(response.getStatusCode().value(),
                new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8)));
    }

    private RawResponse getReturns(String email) {
        return http.get()
                .uri("/api/v1/orders/returns")
                .header("Authorization", "Bearer " + token(email))
                .exchange((request, response) -> new RawResponse(response.getStatusCode().value(),
                        new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8)));
    }

    private RawResponse getReturn(String id, String email) {
        return getReturn(id, email, "BUYER");
    }

    private RawResponse getReturn(String id, String email, String role) {
        return http.get()
                .uri("/api/v1/orders/returns/{id}", id)
                .header("Authorization", "Bearer " + token(email, role))
                .exchange((request, response) -> new RawResponse(response.getStatusCode().value(),
                        new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8)));
    }

    private RawResponse postResolveReturn(String id, String action, String email, String note,
                                          String role) {
        var spec = http.post()
                .uri("/api/v1/orders/returns/{id}/" + action, id)
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .body(note == null ? "{}" : "{\"note\":\"" + note + "\"}");
        if (email != null) {
            String bearer = "LEGACY_ADMIN".equals(role)
                    ? tokenWithLegacyRole(email, "ADMIN")
                    : token(email, role);
            spec = spec.header("Authorization", "Bearer " + bearer);
        }
        return spec.exchange((request, response) -> new RawResponse(response.getStatusCode().value(),
                new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8)));
    }

    private RawResponse patchSubOrderStatus(String subOrderId, String status, String apiKey) {
        var spec = http.patch()
                .uri("/api/v1/orders/sub-orders/{id}/status", subOrderId)
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .body("{\"status\":\"" + status + "\"}");
        if (apiKey != null) {
            spec = spec.header("X-Internal-Api-Key", apiKey);
        }
        return spec.exchange((request, response) -> new RawResponse(response.getStatusCode().value(),
                new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8)));
    }

    private RawResponse getReport(Instant from, Instant to, String apiKey) {
        var spec = http.get()
                .uri(uri -> uri.path("/api/v1/orders/internal/report")
                        .queryParam("from", from.toString())
                        .queryParam("to", to.toString())
                        .build());
        if (apiKey != null) {
            spec = spec.header("X-Internal-Api-Key", apiKey);
        }
        return spec.exchange((request, response) -> new RawResponse(response.getStatusCode().value(),
                new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8)));
    }

    private Order orderWith(String id, Instant createdAt, OrderStatus status) {
        Order order = new Order(id, "ana@example.com", createdAt, status);
        order.addSubOrder(new SubOrder(id + "-sub", "seller-1", status,
                List.of(new OrderItem("offer-1", "cpu-1", "Ryzen 5 7600",
                        new BigDecimal("100000"), 1))));
        return order;
    }

    private RawResponse getInternal(String path, String id, String apiKey) {
        var spec = http.get().uri(path, id);
        if (apiKey != null) {
            spec = spec.header("X-Internal-Api-Key", apiKey);
        }
        return spec.exchange((request, response) -> new RawResponse(response.getStatusCode().value(),
                new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8)));
    }

    private RawResponse getVerifiedPurchase(String buyerEmail, String productId, String apiKey) {
        var spec = http.get()
                .uri("/api/v1/orders/internal/verified-purchase?buyerEmail={buyerEmail}&productId={productId}",
                        buyerEmail, productId);
        if (apiKey != null) {
            spec = spec.header("X-Internal-Api-Key", apiKey);
        }
        return spec.exchange((request, response) -> new RawResponse(response.getStatusCode().value(),
                new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8)));
    }

    private OrderController.OrderResponse createSingleSellerOrder() {
        cart.set(new CartSnapshot("cart-1", List.of(
                item("offer-1", "cpu-1", "Ryzen 5 7600", "seller-1", "100000", 1)),
                new BigDecimal("100000")));
        catalog.put(offer("offer-1", "cpu-1", "Ryzen 5 7600", "seller-1", "100000", 5, true));
        return postOrder("ana@example.com").getBody();
    }

    private RawResponse postPaymentCallback(String orderId, String apiKey) {
        return postInternal("/api/v1/orders/{id}/payment", orderId, apiKey);
    }

    private RawResponse postInternal(String path, String orderId, String apiKey) {
        var spec = http.post().uri(path, orderId);
        if (apiKey != null) {
            spec = spec.header("X-Internal-Api-Key", apiKey);
        }
        return spec.exchange((request, response) -> new RawResponse(response.getStatusCode().value(),
                new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8)));
    }

    private RawResponse getOrderRaw(String orderId, String email) {
        return http.get()
                .uri("/api/v1/orders/{id}", orderId)
                .header("Authorization", "Bearer " + token(email))
                .exchange((request, response) -> new RawResponse(response.getStatusCode().value(),
                        new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8)));
    }

    record RawResponse(int status, String body) {
    }

    private RawResponse postOrderRaw(String email) {
        return postOrderRaw(email, null);
    }

    private RawResponse postOrderRaw(String email, String idempotencyKey) {
        var spec = http.post()
                .uri("/api/v1/orders")
                .header("Authorization", "Bearer " + token(email));
        if (idempotencyKey != null) {
            spec = spec.header("Idempotency-Key", idempotencyKey);
        }
        return spec.exchange((request, response) -> new RawResponse(response.getStatusCode().value(),
                new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8)));
    }

    private int historyStatus(String query) {
        return http.get()
                .uri("/api/v1/orders" + query)
                .header("Authorization", "Bearer " + token("ana@example.com"))
                .exchange((request, response) -> response.getStatusCode().value());
    }

    private OrderController.SubOrderResponse subOrderOf(OrderController.OrderResponse order, String sellerId) {
        return order.subOrders().stream()
                .filter(subOrder -> subOrder.sellerId().equals(sellerId))
                .findFirst().orElseThrow();
    }

    private ResponseEntity<OrderController.OrderResponse> postOrder(String email) {
        return http.post()
                .uri("/api/v1/orders")
                .header("Authorization", "Bearer " + token(email))
                .retrieve().toEntity(OrderController.OrderResponse.class);
    }

    private ResponseEntity<OrderController.OrderResponse> postOrderWithKey(String email,
                                                                           String idempotencyKey) {
        return http.post()
                .uri("/api/v1/orders")
                .header("Authorization", "Bearer " + token(email))
                .header("Idempotency-Key", idempotencyKey)
                .retrieve().toEntity(OrderController.OrderResponse.class);
    }

    private CartItemSnapshot item(String offerId, String productId, String name, String sellerId,
                                  String price, int quantity) {
        return new CartItemSnapshot(offerId, productId, name, sellerId, new BigDecimal(price), quantity);
    }

    private OfferSnapshot offer(String offerId, String productId, String name, String sellerId,
                                String price, int stock, boolean available) {
        return new OfferSnapshot(offerId, productId, name, sellerId, new BigDecimal(price), stock, available);
    }

    private String token(String email) {
        return token(email, "BUYER");
    }

    private String token(String email, String role) {
        return buildToken(email, role, List.of(role));
    }

    private String tokenWithLegacyRole(String email, String role) {
        return buildToken(email, role, null);
    }

    private String buildToken(String email, String role, List<String> roles) {
        SecretKey key = Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8));
        Instant now = Instant.now();
        var builder = Jwts.builder()
                .subject(email)
                .claim("role", role);
        if (roles != null) {
            builder.claim("roles", roles);
        }
        return builder.issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(3600)))
                .signWith(key)
                .compact();
    }
}
