package com.marketplace.payment.api;

import com.marketplace.payment.gateway.MercadoPagoGateway.SplitLine;
import com.marketplace.payment.inventory.InventoryClient;
import com.marketplace.payment.invoicing.InvoicingClient;
import com.marketplace.payment.order.OrderClient;
import com.marketplace.payment.order.OrderSnapshot;
import com.marketplace.payment.repository.PaymentRepository;
import com.marketplace.payment.repository.PaymentSplitLineRepository;
import com.marketplace.payment.seller.SellerClient;
import com.marketplace.payment.seller.SplitProfile;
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
import org.springframework.web.client.RestClient;

import javax.crypto.SecretKey;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SplitFlowIntegrationTest {

    private static final String KEY = "clave-interna-para-desarrollo-1234567890";

    @LocalServerPort int port;
    @Value("${jwt.secret}") String jwtSecret;

    @Autowired FakeOrder orders;
    @Autowired FakeSeller sellers;
    @Autowired FakeGateway gateway;
    @Autowired PaymentRepository payments;
    @Autowired PaymentSplitLineRepository splitLines;

    RestClient http;

    @TestConfiguration
    static class Fakes {

        @Bean @Primary FakeOrder fakeOrder() { return new FakeOrder(); }
        @Bean @Primary FakeSeller fakeSeller() { return new FakeSeller(); }
        @Bean @Primary FakeGateway fakeGateway() { return new FakeGateway(); }
        @Bean @Primary NoopInventory fakeInventory() { return new NoopInventory(); }
        @Bean @Primary NoopInvoicing fakeInvoicing() { return new NoopInvoicing(); }
    }

    static class FakeOrder implements OrderClient {

        final Map<String, OrderSnapshot> snapshots = new HashMap<>();

        @Override public OrderSnapshot order(String orderId, String authorization) {
            return snapshots.get(orderId);
        }
        @Override public void markPaid(String orderId) { }
        @Override public void cancel(String orderId) { }

        void reset() { snapshots.clear(); }
    }

    static class FakeSeller implements SellerClient {

        final Map<String, SplitProfile> profiles = new HashMap<>();

        @Override public SplitProfile byId(String sellerId, String category) {
            return profiles.get(sellerId);
        }

        void put(SplitProfile profile) { profiles.put(profile.sellerId(), profile); }
        void reset() { profiles.clear(); }
    }

    static class FakeGateway implements com.marketplace.payment.gateway.MercadoPagoGateway {

        final List<List<SplitLine>> splitPayloads = new ArrayList<>();

        @Override
        public Preference createPreference(String paymentId, BigDecimal amountArs, String description,
                                           List<SplitLine> splitLines) {
            splitPayloads.add(splitLines == null ? List.of() : splitLines);
            return new Preference("pref-" + paymentId, "https://sandbox.example.com/" + paymentId);
        }

        @Override
        public RefundResult createRefund(String refundId, String paymentReference,
                                         BigDecimal amountArs, String reason) {
            return new RefundResult("reemb-" + refundId);
        }

        void reset() { splitPayloads.clear(); }
    }

    static class NoopInventory implements InventoryClient {
        @Override public void confirm(String orderId) { }
        @Override public void release(String orderId) { }
    }

    static class NoopInvoicing implements InvoicingClient {
        @Override public void issue(String orderId, String paymentId) { }
    }

    @BeforeEach
    void setUp() {
        http = RestClient.builder().baseUrl("http://localhost:" + port).build();
        orders.reset();
        sellers.reset();
        gateway.reset();
        splitLines.deleteAll();
        payments.deleteAll();
    }

    @Test
    void buildsSplitPreferenceAndPersistsCommissionBySubOrder() {
        orders.snapshots.put("order-split", new OrderSnapshot("order-split", "ana@example.com",
                "PENDING_PAYMENT", new BigDecimal("150000.00"), List.of(
                new OrderSnapshot.SubOrder("sub-1", "seller-1", "GPU", new BigDecimal("100000.00")),
                new OrderSnapshot.SubOrder("sub-2", "seller-2", "OTROS", new BigDecimal("50000.00")))));
        sellers.put(new SplitProfile("seller-1", new BigDecimal("0.0300"), "SELLER",
                "mp-seller-1", "LINKED"));
        sellers.put(new SplitProfile("seller-2", new BigDecimal("0.0500"), "GLOBAL",
                "mp-seller-2", "LINKED"));

        String paymentId = createMercadoPagoPayment("order-split");

        assertEquals(1, gateway.splitPayloads.size());
        List<SplitLine> payload = gateway.splitPayloads.get(0);
        assertEquals(2, payload.size());
        assertEquals("sub-1", payload.get(0).subOrderId());
        assertEquals("mp-seller-1", payload.get(0).mpUserId());
        assertEquals(0, payload.get(0).grossArs().compareTo(new BigDecimal("100000.00")));
        assertEquals(0, payload.get(0).commissionArs().compareTo(new BigDecimal("3000.00")));
        assertEquals(0, payload.get(0).sellerAmountArs().compareTo(new BigDecimal("97000.00")));
        assertEquals("sub-2", payload.get(1).subOrderId());
        assertEquals("mp-seller-2", payload.get(1).mpUserId());
        assertEquals(0, payload.get(1).commissionArs().compareTo(new BigDecimal("2500.00")));
        assertEquals(0, payload.get(1).sellerAmountArs().compareTo(new BigDecimal("47500.00")));

        PaymentController.SplitLineResponse[] stored = getSplit(paymentId, KEY);
        assertEquals(2, stored.length);
        assertEquals("SELLER", stored[0].commissionSource());
        assertEquals("GLOBAL", stored[1].commissionSource());
        assertEquals("GPU", stored[0].category());
        assertTrue(stored[0].splitApplied());
        assertEquals(0, new BigDecimal("5500.00").compareTo(
                stored[0].commissionArs().add(stored[1].commissionArs())));
    }

    @Test
    void rejectsPaymentWhenSellerHasNoMercadoPagoAccount() {
        orders.snapshots.put("order-unlinked", new OrderSnapshot("order-unlinked",
                "ana@example.com", "PENDING_PAYMENT", new BigDecimal("100000.00"), List.of(
                new OrderSnapshot.SubOrder("sub-1", "seller-1", "CPU",
                        new BigDecimal("100000.00")))));
        sellers.put(new SplitProfile("seller-1", new BigDecimal("0.0400"), "CATEGORY",
                null, "UNLINKED"));

        assertEquals(409, rawCreate("order-unlinked"));
        assertEquals(0, payments.count());
        assertTrue(gateway.splitPayloads.isEmpty());
    }

    @Test
    void returnsBadGatewayWhenSellerProfileIsMissing() {
        orders.snapshots.put("order-missing-seller", new OrderSnapshot("order-missing-seller",
                "ana@example.com", "PENDING_PAYMENT", new BigDecimal("100000.00"), List.of(
                new OrderSnapshot.SubOrder("sub-1", "seller-inexistente", "OTROS",
                        new BigDecimal("100000.00")))));

        assertEquals(502, rawCreate("order-missing-seller"));
        assertTrue(gateway.splitPayloads.isEmpty());
    }

    @Test
    void protectsSplitEndpointAndHidesItFromOpenApi() {
        assertEquals(401, rawGetSplit("pay-1", null));
        assertEquals(401, rawGetSplit("pay-1", "clave-invalida-1234567890123456"));
        assertEquals(200, rawGetSplit("pay-1", KEY));

        String spec = http.get().uri("/v3/api-docs").retrieve().body(String.class);
        assertNotNull(spec);
        assertTrue(!spec.contains("/api/v1/payments/internal/split")
                || spec.contains("\"hidden\":true"));
    }

    private String createMercadoPagoPayment(String orderId) {
        var response = http.post().uri("/api/v1/payments")
                .header("Authorization", "Bearer " + token("ana@example.com"))
                .body(new PaymentController.CreateRequest(orderId, "MERCADO_PAGO"))
                .retrieve().body(PaymentController.PaymentResponse.class);
        assertNotNull(response);
        return response.id();
    }

    private int rawCreate(String orderId) {
        return http.post().uri("/api/v1/payments")
                .header("Authorization", "Bearer " + token("ana@example.com"))
                .body(new PaymentController.CreateRequest(orderId, "MERCADO_PAGO"))
                .exchange((request, response) -> response.getStatusCode().value());
    }

    private PaymentController.SplitLineResponse[] getSplit(String paymentId, String key) {
        return http.get().uri("/api/v1/payments/internal/split/" + paymentId)
                .header("X-Internal-Api-Key", key)
                .retrieve()
                .body(PaymentController.SplitLineResponse[].class);
    }

    private int rawGetSplit(String paymentId, String key) {
        var spec = http.get().uri("/api/v1/payments/internal/split/" + paymentId);
        if (key != null) {
            spec = spec.header("X-Internal-Api-Key", key);
        }
        return spec.exchange((request, response) -> response.getStatusCode().value());
    }

    private String token(String email) {
        SecretKey key = Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8));
        return Jwts.builder().subject(email)
                .claim("role", "BUYER")
                .claim("roles", List.of("BUYER"))
                .signWith(key)
                .compact();
    }
}
