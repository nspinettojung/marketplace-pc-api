package com.marketplace.payment.api;

import com.marketplace.payment.gateway.MercadoPagoGateway;
import com.marketplace.payment.inventory.InventoryClient;
import com.marketplace.payment.invoicing.InvoicingClient;
import com.marketplace.payment.invoicing.InvoiceIssuanceService;
import com.marketplace.payment.model.PaymentStatus;
import com.marketplace.payment.order.OrderClient;
import com.marketplace.payment.order.OrderSnapshot;
import com.marketplace.payment.seller.SellerClient;
import com.marketplace.payment.seller.SplitProfile;
import com.marketplace.payment.service.RefundService;
import com.marketplace.payment.repository.PaymentRepository;
import com.marketplace.payment.repository.RefundRepository;
import com.marketplace.payment.repository.PendingInvoiceIssuanceRepository;
import com.marketplace.payment.repository.WebhookEventRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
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
import org.springframework.web.client.RestClientException;

import javax.crypto.SecretKey;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class PaymentFlowIntegrationTest {

    @LocalServerPort int port;

    @Value("${jwt.secret}") String jwtSecret;
    @Value("${mercadopago.webhook-secret}") String webhookSecret;
    @Value("${internal.api-key}") String internalKey;

    @Autowired FakeOrder orders;
    @Autowired FakeGateway gateway;
    @Autowired FakeSeller sellers;
    @Autowired FakeInventory inventory;
    @Autowired FakeInvoicing invoicing;
    @Autowired PaymentRepository payments;
    @Autowired RefundRepository refundsRepo;
    @Autowired PendingInvoiceIssuanceRepository pendingIssuances;
    @Autowired InvoiceIssuanceService issuance;
    @Autowired WebhookEventRepository events;
    @Autowired MeterRegistry meterRegistry;

    RestClient http;

    @TestConfiguration
    static class Fakes {

        @Bean
        @Primary
        FakeOrder orderClient() {
            return new FakeOrder();
        }

        @Bean
        @Primary
        FakeGateway fakeMercadoPagoGateway() {
            return new FakeGateway();
        }

        @Bean
        @Primary
        FakeInventory inventoryClient() {
            return new FakeInventory();
        }

        @Bean
        @Primary
        FakeInvoicing invoicingClient() {
            return new FakeInvoicing();
        }

        @Bean
        @Primary
        FakeSeller sellerClient() {
            return new FakeSeller();
        }
    }

    static class FakeSeller implements SellerClient {

        final Map<String, SplitProfile> profiles = new HashMap<>();

        @Override
        public SplitProfile byId(String sellerId, String category) {
            return profiles.get(sellerId);
        }

        void put(SplitProfile profile) {
            profiles.put(profile.sellerId(), profile);
        }

        void reset() {
            profiles.clear();
        }
    }

    static class FakeOrder implements OrderClient {

        private final Map<String, OrderSnapshot> snapshots = new HashMap<>();
        private final List<String> paidOrders = new ArrayList<>();
        private final List<String> cancelledOrders = new ArrayList<>();

        @Override
        public OrderSnapshot order(String orderId, String authorization) {
            return snapshots.get(orderId);
        }

        @Override
        public void markPaid(String orderId) {
            paidOrders.add(orderId);
        }

        @Override
        public void cancel(String orderId) {
            cancelledOrders.add(orderId);
        }

        void put(OrderSnapshot snapshot) {
            snapshots.put(snapshot.id(), snapshot);
        }

        void reset() {
            snapshots.clear();
            paidOrders.clear();
            cancelledOrders.clear();
        }
    }

    static class FakeInventory implements InventoryClient {

        private final List<String> confirmed = new ArrayList<>();
        private final List<String> released = new ArrayList<>();

        @Override
        public void confirm(String orderId) {
            confirmed.add(orderId);
        }

        @Override
        public void release(String orderId) {
            released.add(orderId);
        }

        void reset() {
            confirmed.clear();
            released.clear();
        }
    }

    static class FakeInvoicing implements InvoicingClient {

        record Call(String orderId, String paymentId) {
        }

        private final List<Call> calls = new ArrayList<>();
        private RuntimeException failure;

        @Override
        public void issue(String orderId, String paymentId) {
            if (failure != null) {
                throw failure;
            }
            calls.add(new Call(orderId, paymentId));
        }

        void failWith(RuntimeException failure) {
            this.failure = failure;
        }

        void reset() {
            calls.clear();
            failure = null;
        }
    }

    static class FakeGateway implements MercadoPagoGateway {

        private final List<String> paymentIds = new ArrayList<>();
        private final List<String> refundIds = new ArrayList<>();
        private final List<List<SplitLine>> splitPayloads = new ArrayList<>();
        private RuntimeException refundFailure;

        @Override
        public Preference createPreference(String paymentId, BigDecimal amountArs, String description,
                                           List<SplitLine> splitLines) {
            paymentIds.add(paymentId);
            splitPayloads.add(splitLines == null ? List.of() : splitLines);
            return new Preference("pref-" + paymentId,
                    "https://sandbox.example.com/checkout?pref=" + paymentId);
        }

        @Override
        public RefundResult createRefund(String refundId, String paymentReference, BigDecimal amountArs,
                                         String reason) {
            if (refundFailure != null) {
                throw refundFailure;
            }
            refundIds.add(refundId);
            return new RefundResult("reemb-" + refundId);
        }

        void failRefundsWith(RuntimeException failure) {
            this.refundFailure = failure;
        }

        void reset() {
            paymentIds.clear();
            refundIds.clear();
            splitPayloads.clear();
            refundFailure = null;
        }
    }

    @BeforeEach
    void setUp() {
        http = RestClient.builder().baseUrl("http://localhost:" + port).build();
        orders.reset();
        gateway.reset();
        sellers.reset();
        inventory.reset();
        invoicing.reset();
        pendingIssuances.deleteAll();
        refundsRepo.deleteAll();
        payments.deleteAll();
        events.deleteAll();
    }

    @Test
    void exposesPendingInvoiceGauge() {
        Gauge gauge = meterRegistry.find("marketplace.invoices.pending").gauge();

        assertNotNull(gauge);
        assertEquals(pendingIssuances.count(), gauge.value(), 0.001);
    }

    @Test
    void createsTransferPayment() {
        orders.put(new OrderSnapshot("order-1", "ana@example.com", "PENDING_PAYMENT",
                new BigDecimal("729990")));

        ResponseEntity<PaymentController.PaymentResponse> response = http.post()
                .uri("/api/v1/payments")
                .header("Authorization", "Bearer " + token("ana@example.com"))
                .body(new PaymentController.CreateRequest("order-1", "TRANSFER"))
                .retrieve().toEntity(PaymentController.PaymentResponse.class);

        assertEquals(201, response.getStatusCode().value());
        PaymentController.PaymentResponse payment = response.getBody();
        assertNotNull(payment);
        assertNotNull(payment.id());
        assertEquals("order-1", payment.orderId());
        assertEquals("TRANSFER", payment.method());
        assertEquals("PENDING", payment.status());
        assertEquals(0, payment.amountArs().compareTo(new BigDecimal("729990")));
        assertNotNull(payment.transfer());
        assertEquals("marketplace.mp", payment.transfer().alias());
        assertEquals("0000003100010000000001", payment.transfer().cbu());
        assertEquals("Marketplace SA", payment.transfer().holder());
        assertNotNull(payment.expiresAt());
        assertTrue(payment.expiresAt().isAfter(Instant.now()));
    }

    @Test
    void createsMercadoPagoPreference() {
        orders.put(new OrderSnapshot("order-2", "ana@example.com", "PENDING_PAYMENT",
                new BigDecimal("489990")));

        ResponseEntity<PaymentController.PaymentResponse> response = http.post()
                .uri("/api/v1/payments")
                .header("Authorization", "Bearer " + token("ana@example.com"))
                .body(new PaymentController.CreateRequest("order-2", "MERCADO_PAGO"))
                .retrieve().toEntity(PaymentController.PaymentResponse.class);

        assertEquals(201, response.getStatusCode().value());
        PaymentController.PaymentResponse payment = response.getBody();
        assertNotNull(payment);
        assertEquals("MERCADO_PAGO", payment.method());
        assertEquals("PENDING", payment.status());
        assertEquals(0, payment.amountArs().compareTo(new BigDecimal("489990")));
        assertEquals("pref-" + payment.id(), payment.preferenceId());
        assertEquals("https://sandbox.example.com/checkout?pref=" + payment.id(), payment.initPoint());
        assertEquals(null, payment.transfer());
        assertEquals(List.of(payment.id()), gateway.paymentIds);
    }

    @Test
    void rejectsPaymentForAnotherBuyersOrder() {
        orders.put(new OrderSnapshot("order-3", "beto@example.com", "PENDING_PAYMENT",
                new BigDecimal("100000")));

        RawResponse response = postRaw("ana@example.com",
                new PaymentController.CreateRequest("order-3", "TRANSFER"));

        assertEquals(403, response.status());
        assertTrue(payments.findAll().isEmpty());
    }

    @Test
    void rejectsPaymentForMissingOrder() {
        RawResponse response = postRaw("ana@example.com",
                new PaymentController.CreateRequest("no-existe", "TRANSFER"));

        assertEquals(404, response.status());
        assertTrue(payments.findAll().isEmpty());
    }

    @Test
    void rejectsPaymentWhenOrderIsNotPending() {
        orders.put(new OrderSnapshot("order-4", "ana@example.com", "PAID",
                new BigDecimal("100000")));

        RawResponse response = postRaw("ana@example.com",
                new PaymentController.CreateRequest("order-4", "TRANSFER"));

        assertEquals(409, response.status());
        assertTrue(payments.findAll().isEmpty());
    }

    @Test
    void rejectsPaymentWithoutToken() {
        orders.put(new OrderSnapshot("order-5", "ana@example.com", "PENDING_PAYMENT",
                new BigDecimal("100000")));

        RawResponse response = postRaw(null,
                new PaymentController.CreateRequest("order-5", "TRANSFER"));

        assertEquals(401, response.status());
        assertTrue(payments.findAll().isEmpty());
    }

    @Test
    void rejectsUnknownPaymentMethod() {
        orders.put(new OrderSnapshot("order-6", "ana@example.com", "PENDING_PAYMENT",
                new BigDecimal("100000")));

        RawResponse response = postRaw("ana@example.com",
                new PaymentController.CreateRequest("order-6", "BITCOIN"));

        assertEquals(400, response.status());
        assertTrue(payments.findAll().isEmpty());
    }

    @Test
    void rejectsInvalidIdentifiers() {
        orders.put(new OrderSnapshot("order-8", "ana@example.com", "PENDING_PAYMENT",
                new BigDecimal("100000")));

        assertEquals(400, postRaw("ana@example.com",
                new PaymentController.CreateRequest("order 8", "TRANSFER")).status());
        assertEquals(400, postRaw("ana@example.com",
                new PaymentController.CreateRequest("o".repeat(129), "TRANSFER")).status());
        assertEquals(400, getRaw("pago con espacios", "ana@example.com").status());
        assertTrue(payments.findAll().isEmpty());
    }

    @Test
    void returnsPaymentDetailOnlyToItsOwner() {
        orders.put(new OrderSnapshot("order-7", "ana@example.com", "PENDING_PAYMENT",
                new BigDecimal("200000")));
        PaymentController.PaymentResponse created = http.post()
                .uri("/api/v1/payments")
                .header("Authorization", "Bearer " + token("ana@example.com"))
                .body(new PaymentController.CreateRequest("order-7", "TRANSFER"))
                .retrieve().toEntity(PaymentController.PaymentResponse.class).getBody();
        assertNotNull(created);

        ResponseEntity<PaymentController.PaymentResponse> own = http.get()
                .uri("/api/v1/payments/{id}", created.id())
                .header("Authorization", "Bearer " + token("ana@example.com"))
                .retrieve().toEntity(PaymentController.PaymentResponse.class);

        assertEquals(200, own.getStatusCode().value());
        assertNotNull(own.getBody());
        assertEquals(created.id(), own.getBody().id());
        assertEquals("PENDING", own.getBody().status());
        assertEquals("marketplace.mp", own.getBody().transfer().alias());

        assertEquals(403, getRaw(created.id(), "beto@example.com").status());
        assertEquals(404, getRaw("no-existe", "ana@example.com").status());
        assertEquals(401, getRaw(created.id(), null).status());
    }

    private RawResponse getRaw(String paymentId, String email) {
        var spec = http.get().uri("/api/v1/payments/{id}", paymentId);
        if (email != null) {
            spec = spec.header("Authorization", "Bearer " + token(email));
        }
        return spec.exchange((req, res) -> new RawResponse(
                res.getStatusCode().value(),
                new String(res.getBody().readAllBytes(), StandardCharsets.UTF_8)));
    }

    @Test
    void rejectsInvalidBearerEvenOnPublicWebhook() {
        RawResponse response = http.post()
                .uri("/api/v1/payments/webhooks/mercadopago")
                .header("Authorization", "Bearer no-es-un-jwt")
                .body(new PaymentController.WebhookRequest("evt-x", "pago-x", "approved"))
                .exchange((request, res) -> new RawResponse(
                        res.getStatusCode().value(),
                        new String(res.getBody().readAllBytes(), StandardCharsets.UTF_8)));

        assertEquals(401, response.status());
        assertTrue(response.body().contains("se requiere autenticación"));
    }

    @Test
    void rejectsWebhookWithInvalidSignature() {
        PaymentController.PaymentResponse payment = createTransfer("order-9", "ana@example.com");
        String ts = "1760000000";

        RawResponse response = postWebhook(
                "ts=" + ts + ",v1=deadbeef", "req-1",
                new PaymentController.WebhookRequest("evt-9", payment.id(), "approved"));

        assertEquals(401, response.status());
        assertEquals(PaymentStatus.PENDING,
                payments.findById(payment.id()).orElseThrow().getStatus());
        assertTrue(orders.paidOrders.isEmpty());
        assertTrue(events.findAll().isEmpty());
    }

    @Test
    void rejectsWebhookWithoutSignature() {
        PaymentController.PaymentResponse payment = createTransfer("order-10", "ana@example.com");

        RawResponse response = postWebhook(
                null, "req-1",
                new PaymentController.WebhookRequest("evt-10", payment.id(), "approved"));

        assertEquals(401, response.status());
        assertEquals(PaymentStatus.PENDING,
                payments.findById(payment.id()).orElseThrow().getStatus());
        assertTrue(orders.paidOrders.isEmpty());
        assertTrue(events.findAll().isEmpty());
    }

    @Test
    void rejectsIncompleteWebhook() {
        PaymentController.PaymentResponse payment = createTransfer("order-11", "ana@example.com");
        String ts = "1760000000";

        RawResponse response = postWebhook(
                signature(payment.id(), "req-1", ts), "req-1",
                new PaymentController.WebhookRequest("evt-11", payment.id(), null));

        assertEquals(400, response.status());
        assertEquals(PaymentStatus.PENDING,
                payments.findById(payment.id()).orElseThrow().getStatus());
        assertTrue(orders.paidOrders.isEmpty());
        assertTrue(events.findAll().isEmpty());
    }

    @Test
    void ignoresWebhookReplayedWithSameEventId() {
        PaymentController.PaymentResponse payment = createTransfer("order-12", "ana@example.com");
        String ts = "1760000000";
        String signature = signature(payment.id(), "req-1", ts);
        PaymentController.WebhookRequest request =
                new PaymentController.WebhookRequest("evt-12", payment.id(), "approved");

        RawResponse first = postWebhook(signature, "req-1", request);
        RawResponse second = postWebhook(signature, "req-1", request);

        assertEquals(200, first.status());
        assertTrue(first.body().contains("PROCESSED"));
        assertEquals(200, second.status());
        assertTrue(second.body().contains("IGNORED"));
        assertEquals(1, events.count());
        assertEquals(List.of("order-12"), orders.paidOrders);
        assertEquals(List.of("order-12"), inventory.confirmed);
        assertEquals(List.of(new FakeInvoicing.Call("order-12", payment.id())), invoicing.calls);
    }

    @Test
    void rejectsPaymentFromWebhook() {
        PaymentController.PaymentResponse payment = createTransfer("order-13", "ana@example.com");
        String ts = "1760000000";
        double before = counterValue("marketplace.payments.rejected.total");

        RawResponse response = postWebhook(
                signature(payment.id(), "req-1", ts), "req-1",
                new PaymentController.WebhookRequest("evt-13", payment.id(), "rejected"));

        assertEquals(200, response.status());
        assertEquals(before + 1, counterValue("marketplace.payments.rejected.total"));
        assertEquals(PaymentStatus.REJECTED,
                payments.findById(payment.id()).orElseThrow().getStatus());
        assertTrue(orders.paidOrders.isEmpty());
        // el rechazo no libera la reserva ni cancela la orden: queda margen para reintentar
        assertTrue(inventory.released.isEmpty());
        assertTrue(orders.cancelledOrders.isEmpty());
    }

    @Test
    void doesNotApprovePaymentAlreadyRejected() {
        PaymentController.PaymentResponse payment = createTransfer("order-14", "ana@example.com");
        String ts = "1760000000";

        postWebhook(signature(payment.id(), "req-1", ts), "req-1",
                new PaymentController.WebhookRequest("evt-14a", payment.id(), "rejected"));
        RawResponse response = postWebhook(
                signature(payment.id(), "req-2", ts), "req-2",
                new PaymentController.WebhookRequest("evt-14b", payment.id(), "approved"));

        assertEquals(409, response.status());
        assertEquals(PaymentStatus.REJECTED,
                payments.findById(payment.id()).orElseThrow().getStatus());
        assertTrue(orders.paidOrders.isEmpty());
        assertTrue(inventory.released.isEmpty());
        assertTrue(orders.cancelledOrders.isEmpty());
        assertTrue(inventory.confirmed.isEmpty());
    }

    @Test
    void allowsRetryingWithANewPaymentAfterRejection() {
        PaymentController.PaymentResponse rejected = createTransfer("order-17", "ana@example.com");
        postWebhook(signature(rejected.id(), "req-1", "1760000000"), "req-1",
                new PaymentController.WebhookRequest("evt-17a", rejected.id(), "rejected"));

        PaymentController.PaymentResponse retried =
                createPayment("order-17", "ana@example.com", "TRANSFER");

        assertNotNull(retried);
        assertNotEquals(rejected.id(), retried.id());
        assertEquals("PENDING", retried.status());
        assertEquals(PaymentStatus.REJECTED,
                payments.findById(rejected.id()).orElseThrow().getStatus());
        assertEquals(2, payments.count());
    }

    @Test
    void allowsRetryingWithAnotherMethodAfterRejection() {
        PaymentController.PaymentResponse rejected = createTransfer("order-18", "ana@example.com");
        postWebhook(signature(rejected.id(), "req-1", "1760000000"), "req-1",
                new PaymentController.WebhookRequest("evt-18a", rejected.id(), "rejected"));

        PaymentController.PaymentResponse retried =
                createPayment("order-18", "ana@example.com", "MERCADO_PAGO");

        assertNotNull(retried);
        assertEquals("MERCADO_PAGO", retried.method());
        assertEquals("PENDING", retried.status());
        assertNotNull(retried.initPoint());
        assertEquals(List.of(retried.id()), gateway.paymentIds);
    }

    @Test
    void approvesAfterRetryingARejectedPayment() {
        PaymentController.PaymentResponse rejected = createTransfer("order-19", "ana@example.com");
        postWebhook(signature(rejected.id(), "req-1", "1760000000"), "req-1",
                new PaymentController.WebhookRequest("evt-19a", rejected.id(), "rejected"));
        PaymentController.PaymentResponse retried =
                createPayment("order-19", "ana@example.com", "TRANSFER");
        assertNotNull(retried);

        RawResponse response = postWebhook(
                signature(retried.id(), "req-2", "1760000000"), "req-2",
                new PaymentController.WebhookRequest("evt-19b", retried.id(), "approved"));

        assertEquals(200, response.status());
        assertEquals(PaymentStatus.APPROVED,
                payments.findById(retried.id()).orElseThrow().getStatus());
        assertEquals(PaymentStatus.REJECTED,
                payments.findById(rejected.id()).orElseThrow().getStatus());
        assertEquals(List.of("order-19"), orders.paidOrders);
        assertEquals(List.of("order-19"), inventory.confirmed);
        assertEquals(List.of(new FakeInvoicing.Call("order-19", retried.id())), invoicing.calls);
        assertTrue(inventory.released.isEmpty());
        assertTrue(orders.cancelledOrders.isEmpty());
    }

    @Test
    void cancelledWebhookAlsoAllowsRetrying() {
        PaymentController.PaymentResponse cancelled = createTransfer("order-20", "ana@example.com");
        RawResponse response = postWebhook(
                signature(cancelled.id(), "req-1", "1760000000"), "req-1",
                new PaymentController.WebhookRequest("evt-20a", cancelled.id(), "cancelled"));

        assertEquals(200, response.status());
        assertEquals(PaymentStatus.REJECTED,
                payments.findById(cancelled.id()).orElseThrow().getStatus());
        assertTrue(inventory.released.isEmpty());
        assertTrue(orders.cancelledOrders.isEmpty());

        PaymentController.PaymentResponse retried =
                createPayment("order-20", "ana@example.com", "TRANSFER");
        assertNotNull(retried);
        assertNotEquals(cancelled.id(), retried.id());
        assertEquals("PENDING", retried.status());
    }

    @Test
    void reusesPendingPaymentWhenRetryingSameMethod() {
        orders.put(new OrderSnapshot("order-21", "ana@example.com", "PENDING_PAYMENT",
                new BigDecimal("200000")));

        PaymentController.PaymentResponse first =
                createPayment("order-21", "ana@example.com", "TRANSFER");
        PaymentController.PaymentResponse second =
                createPayment("order-21", "ana@example.com", "TRANSFER");

        assertNotNull(first);
        assertNotNull(second);
        assertEquals(first.id(), second.id());
        assertEquals(1, payments.count());
    }

    @Test
    void approvesPaymentFromValidWebhook() {
        PaymentController.PaymentResponse payment = createTransfer("order-8", "ana@example.com");
        String ts = "1760000000";
        double before = counterValue("marketplace.payments.approved.total");

        RawResponse response = postWebhook(
                signature(payment.id(), "req-1", ts), "req-1",
                new PaymentController.WebhookRequest("evt-1", payment.id(), "approved"));

        assertEquals(200, response.status());
        assertEquals(before + 1, counterValue("marketplace.payments.approved.total"));
        assertEquals(PaymentStatus.APPROVED,
                payments.findById(payment.id()).orElseThrow().getStatus());
        assertEquals(List.of("order-8"), orders.paidOrders);
        assertEquals(List.of("order-8"), inventory.confirmed);
        assertEquals(List.of(new FakeInvoicing.Call("order-8", payment.id())), invoicing.calls);
        assertTrue(pendingIssuances.findAll().isEmpty());
    }

    @Test
    void approvesPaymentEvenIfInvoicingFails() {
        PaymentController.PaymentResponse payment = createTransfer("order-15", "ana@example.com");
        String ts = "1760000000";
        invoicing.failWith(new RestClientException("invoicing ca��do"));

        RawResponse response = postWebhook(
                signature(payment.id(), "req-1", ts), "req-1",
                new PaymentController.WebhookRequest("evt-15", payment.id(), "approved"));

        assertEquals(200, response.status());
        assertEquals(PaymentStatus.APPROVED,
                payments.findById(payment.id()).orElseThrow().getStatus());
        assertEquals(List.of("order-15"), orders.paidOrders);
        assertEquals(List.of("order-15"), inventory.confirmed);
        assertEquals(1, pendingIssuances.findAll().size());
        assertEquals("order-15", pendingIssuances.findAll().get(0).getOrderId());
        assertEquals(payment.id(), pendingIssuances.findAll().get(0).getPaymentId());
    }

    @Test
    void retriesPendingInvoicingUntilItSucceeds() {
        PaymentController.PaymentResponse payment = createTransfer("order-16", "ana@example.com");
        String ts = "1760000000";
        invoicing.failWith(new RestClientException("invoicing ca��do"));

        postWebhook(signature(payment.id(), "req-1", ts), "req-1",
                new PaymentController.WebhookRequest("evt-16", payment.id(), "approved"));

        assertEquals(1, pendingIssuances.findAll().size());

        invoicing.reset();
        issuance.retryPending();

        assertEquals(List.of(new FakeInvoicing.Call("order-16", payment.id())), invoicing.calls);
        assertTrue(pendingIssuances.findAll().isEmpty());

        // idempotente: otro barrido no vuelve a emitir
        issuance.retryPending();
        assertEquals(1, invoicing.calls.size());
    }

    @Test
    void refundsApprovedPaymentPartiallyAndFullyWithIdempotency() {
        PaymentController.PaymentResponse payment = createTransfer("order-refund-1", "ana@example.com");
        approve(payment.id(), "evt-refund-1");
        double refundedBefore = counterValue("marketplace.payments.refunded.total");

        var first = postRefund(new RefundService.CreateRefundRequest(payment.id(), "return-1",
                "key-1", "soporte@example.com", new BigDecimal("50000"), "Producto defectuoso"));
        assertEquals(201, first.status(), first.body());
        var firstBody = read(first, RefundService.RefundResponse.class);
        assertEquals("REFUNDED", firstBody.status());
        assertEquals("TRANSFER", firstBody.method());
        assertEquals("return-1", firstBody.returnId());
        assertNotNull(firstBody.resolvedAt());

        var replay = postRefund(new RefundService.CreateRefundRequest(payment.id(), "return-1",
                "key-1", "soporte@example.com", new BigDecimal("50000"), "Producto defectuoso"));
        assertEquals(201, replay.status());
        assertEquals(firstBody.id(), read(replay, RefundService.RefundResponse.class).id());

        var conflictingKey = postRefund(new RefundService.CreateRefundRequest(payment.id(), "return-1",
                "key-1", "soporte@example.com", new BigDecimal("60000"), "Otro motivo"));
        assertEquals(409, conflictingKey.status());

        var second = postRefund(new RefundService.CreateRefundRequest(payment.id(), "return-2",
                "key-2", "admin@example.com", new BigDecimal("150000"), "Arrepentimiento"));
        assertEquals(201, second.status());
        assertEquals("REFUNDED", read(second, RefundService.RefundResponse.class).status());

        var excess = postRefund(new RefundService.CreateRefundRequest(payment.id(), "return-3",
                "key-3", "admin@example.com", new BigDecimal("1"), "Exceso"));
        assertEquals(409, excess.status());

        var byPayment = getRaw("GET", "/api/v1/payments/internal/refunds/payment/" + payment.id(),
                internalKey);
        assertEquals(200, byPayment.status());
        var list = read(byPayment, RefundService.RefundListResponse.class);
        assertEquals(2, list.items().size());
        assertEquals(0, list.refundedArs().compareTo(new BigDecimal("200000")));
        assertEquals(0, list.remainingArs().compareTo(BigDecimal.ZERO));
        assertEquals(2, counterValue("marketplace.payments.refunded.total") - refundedBefore, 0.001);

        var internalOrder = getRaw("GET", "/api/v1/payments/internal/by-order/order-refund-1",
                internalKey);
        assertEquals(200, internalOrder.status());
        assertEquals(payment.id(), read(internalOrder, PaymentController.PaymentResponse.class).id());
    }

    @Test
    void handlesProviderFailureAndRetriesUntilRefunded() {
        PaymentController.PaymentResponse payment = createPayment("order-refund-2",
                "ana@example.com", "MERCADO_PAGO");
        approve(payment.id(), "evt-refund-2");
        double refundedBefore = counterValue("marketplace.payments.refunded.total");
        gateway.failRefundsWith(new RestClientException("proveedor caído"));

        var created = postRefund(new RefundService.CreateRefundRequest(payment.id(), "return-10",
                "key-10", "soporte@example.com", new BigDecimal("200000"), "No era lo esperado"));
        assertEquals(201, created.status());
        var failed = read(created, RefundService.RefundResponse.class);
        assertEquals("FAILED", failed.status());
        assertTrue(failed.lastError().contains("proveedor caído"));

        gateway.failRefundsWith(null);
        var retried = postRawWithKey("POST",
                "/api/v1/payments/internal/refunds/" + failed.id() + "/retry", internalKey);
        assertEquals(200, retried.status());
        var refunded = read(retried, RefundService.RefundResponse.class);
        assertEquals("REFUNDED", refunded.status());
        assertEquals("reemb-" + failed.id(), refunded.providerReference());
        assertEquals(List.of(failed.id()), gateway.refundIds);
        assertEquals(1, counterValue("marketplace.payments.refunded.total") - refundedBefore, 0.001);

        var again = postRawWithKey("POST",
                "/api/v1/payments/internal/refunds/" + failed.id() + "/retry", internalKey);
        assertEquals(200, again.status());
        assertEquals("REFUNDED", read(again, RefundService.RefundResponse.class).status());
        assertEquals(1, counterValue("marketplace.payments.refunded.total") - refundedBefore, 0.001);
    }

    @Test
    void retriesAllPendingRefundsThroughInternalEndpoint() {
        PaymentController.PaymentResponse payment = createPayment("order-refund-3",
                "ana@example.com", "MERCADO_PAGO");
        approve(payment.id(), "evt-refund-3");
        gateway.failRefundsWith(new RestClientException("sin conexión"));

        var first = read(postRefund(new RefundService.CreateRefundRequest(payment.id(), "return-20",
                "key-20", "admin@example.com", new BigDecimal("100000"), "Motivo 1")),
                RefundService.RefundResponse.class);
        var second = read(postRefund(new RefundService.CreateRefundRequest(payment.id(), "return-21",
                "key-21", "admin@example.com", new BigDecimal("100000"), "Motivo 2")),
                RefundService.RefundResponse.class);
        assertEquals("FAILED", first.status());
        assertEquals("FAILED", second.status());

        assertEquals(401, postRawWithKey("POST", "/api/v1/payments/internal/refunds/retry", null)
                .status());
        gateway.failRefundsWith(null);
        assertEquals(200, postRawWithKey("POST",
                "/api/v1/payments/internal/refunds/retry", internalKey).status());
        assertEquals("REFUNDED", read(getRaw("GET",
                "/api/v1/payments/internal/refunds/" + first.id(), internalKey),
                RefundService.RefundResponse.class).status());
        assertEquals("REFUNDED", read(getRaw("GET",
                "/api/v1/payments/internal/refunds/" + second.id(), internalKey),
                RefundService.RefundResponse.class).status());
    }

    @Test
    void validatesRefundInputsPermissionsAndPaymentState() {
        PaymentController.PaymentResponse pending = createTransfer("order-refund-4", "ana@example.com");
        var valid = new RefundService.CreateRefundRequest(pending.id(), "return-30", "key-30",
                "soporte@example.com", new BigDecimal("10000"), "Motivo");

        assertEquals(401, internal("POST", "/api/v1/payments/internal/refunds", null, valid)
                .status());
        assertEquals(401, internal("POST", "/api/v1/payments/internal/refunds", "clave-mala", valid)
                .status());
        assertEquals(401, getRaw("GET", "/api/v1/payments/internal/refunds/whatever", null).status());
        assertEquals(401, getRaw("GET", "/api/v1/payments/internal/by-order/order-refund-4", null)
                .status());

        var body = postRefund(valid);
        assertEquals(409, body.status());
        assertTrue(body.body().contains("solo se pueden reembolsar pagos aprobados"));

        assertEquals(404, postRefund(new RefundService.CreateRefundRequest("no-existe", "return-31",
                "key-31", "soporte@example.com", new BigDecimal("10000"), "Motivo")).status());
        assertEquals(400, postRefund(new RefundService.CreateRefundRequest(pending.id(), "return-31",
                "key-31", "soporte@example.com", new BigDecimal("10.123"), "Motivo")).status());
        assertEquals(400, postRefund(new RefundService.CreateRefundRequest(pending.id(), "return-31",
                "key-31", "soporte@example.com", BigDecimal.ZERO, "Motivo")).status());
        assertEquals(400, postRefund(new RefundService.CreateRefundRequest(pending.id(), "return-31",
                "key-31", "soporte@example.com", new BigDecimal("10000"), "   ")).status());
        assertEquals(400, postRefund(new RefundService.CreateRefundRequest("missing payment",
                "return-31", "key-31", "soporte@example.com", new BigDecimal("10000"), "Motivo"))
                .status());

        approve(pending.id(), "evt-refund-4");
        assertEquals(201, postRefund(valid).status());
        assertEquals(409, postRefund(new RefundService.CreateRefundRequest(pending.id(), "return-30",
                "key-32", "soporte@example.com", new BigDecimal("10000"), "Motivo duplicado"))
                .status());
        assertEquals(404, getRaw("GET", "/api/v1/payments/internal/refunds/does-not-exist",
                internalKey).status());
        assertEquals(404, getRaw("GET",
                "/api/v1/payments/internal/by-order/order-sin-pago", internalKey).status());
    }

    private void approve(String paymentId, String eventId) {
        String ts = "1760000000";
        var response = postWebhook(signature(paymentId, eventId, ts), eventId,
                new PaymentController.WebhookRequest(eventId, paymentId, "approved"));
        assertEquals(200, response.status());
    }

    private RawResponse postRefund(RefundService.CreateRefundRequest request) {
        return internal("POST", "/api/v1/payments/internal/refunds", internalKey, request);
    }

    private RawResponse postRawWithKey(String method, String path, String key) {
        return internal(method, path, key, null);
    }

    private RawResponse getRaw(String method, String path, String key) {
        return internal(method, path, key, null);
    }

    private RawResponse internal(String method, String path, String key, Object body) {
        if ("GET".equals(method)) {
            var spec = http.get().uri(path);
            if (key != null) {
                spec = spec.header("X-Internal-Api-Key", key);
            }
            return exchange(spec);
        }
        if ("POST".equals(method)) {
            var spec = http.post().uri(path);
            if (key != null) {
                spec = spec.header("X-Internal-Api-Key", key);
            }
            return body == null
                    ? exchange(spec)
                    : exchange(spec.body(body));
        }
        throw new IllegalArgumentException(method);
    }

    private RawResponse exchange(RestClient.RequestHeadersSpec<?> spec) {
        return spec.exchange((req, res) -> new RawResponse(res.getStatusCode().value(),
                new String(res.getBody().readAllBytes(), StandardCharsets.UTF_8)));
    }

    private <T> T read(RawResponse response, Class<T> type) {
        try {
            return tools.jackson.databind.json.JsonMapper.builder()
                    .build()
                    .readValue(response.body(), type);
        } catch (Exception exception) {
            throw new IllegalStateException("no se pudo leer la respuesta: " + response.body(),
                    exception);
        }
    }

    private PaymentController.PaymentResponse createTransfer(String orderId, String email) {
        orders.put(new OrderSnapshot(orderId, email, "PENDING_PAYMENT", new BigDecimal("200000")));
        return createPayment(orderId, email, "TRANSFER");
    }

    private PaymentController.PaymentResponse createPayment(String orderId, String email,
                                                            String method) {
        orders.put(new OrderSnapshot(orderId, email, "PENDING_PAYMENT", new BigDecimal("200000")));
        return http.post()
                .uri("/api/v1/payments")
                .header("Authorization", "Bearer " + token(email))
                .body(new PaymentController.CreateRequest(orderId, method))
                .retrieve().toEntity(PaymentController.PaymentResponse.class).getBody();
    }

    private double counterValue(String name) {
        Counter counter = meterRegistry.find(name).counter();
        assertNotNull(counter, "debe existir el contador " + name);
        return counter.count();
    }

    private String signature(String paymentId, String requestId, String ts) {
        try {
            javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
            mac.init(new javax.crypto.spec.SecretKeySpec(
                    webhookSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] hash = mac.doFinal(("id:" + paymentId + ";request-id:" + requestId
                    + ";ts:" + ts + ";").getBytes(StandardCharsets.UTF_8));
            return "ts=" + ts + ",v1=" + java.util.HexFormat.of().formatHex(hash);
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    private RawResponse postWebhook(String signature, String requestId,
                                    PaymentController.WebhookRequest request) {
        var spec = http.post().uri("/api/v1/payments/webhooks/mercadopago");
        if (signature != null) {
            spec = spec.header("x-signature", signature);
        }
        if (requestId != null) {
            spec = spec.header("x-request-id", requestId);
        }
        return spec.body(request).exchange((req, res) -> new RawResponse(
                res.getStatusCode().value(),
                new String(res.getBody().readAllBytes(), StandardCharsets.UTF_8)));
    }

    record RawResponse(int status, String body) {
    }

    private RawResponse postRaw(String email, PaymentController.CreateRequest request) {
        var spec = http.post().uri("/api/v1/payments");
        if (email != null) {
            spec = spec.header("Authorization", "Bearer " + token(email));
        }
        return spec.body(request).exchange((req, res) -> new RawResponse(
                res.getStatusCode().value(),
                new String(res.getBody().readAllBytes(), StandardCharsets.UTF_8)));
    }

    private String token(String email) {
        SecretKey key = Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8));
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(email)
                .claim("role", "BUYER")
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(3600)))
                .signWith(key)
                .compact();
    }
}
