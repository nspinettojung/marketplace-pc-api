package com.marketplace.payment.api;

import com.marketplace.payment.gateway.MercadoPagoGateway;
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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "mercadopago.unlinked-policy=ALLOW")
class SplitFallbackIntegrationTest {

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

    static class FakeGateway implements MercadoPagoGateway {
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
    void omitsSplitButKeepsCommissionWhenSellerIsUnlinked() {
        orders.snapshots.put("order-fallback", new OrderSnapshot("order-fallback",
                "ana@example.com", "PENDING_PAYMENT", new BigDecimal("100000.00"), List.of(
                new OrderSnapshot.SubOrder("sub-1", "seller-1", "GPU",
                        new BigDecimal("100000.00")))));
        sellers.put(new SplitProfile("seller-1", new BigDecimal("0.0400"), "CATEGORY",
                null, "UNLINKED"));

        PaymentController.PaymentResponse payment = http.post().uri("/api/v1/payments")
                .header("Authorization", "Bearer " + token("ana@example.com"))
                .body(new PaymentController.CreateRequest("order-fallback", "MERCADO_PAGO"))
                .retrieve().body(PaymentController.PaymentResponse.class);
        assertNotNull(payment);

        assertEquals(1, payments.count());
        assertEquals(List.of(List.of()), gateway.splitPayloads);

        PaymentController.SplitLineResponse[] stored = http.get()
                .uri("/api/v1/payments/internal/split/" + payment.id())
                .header("X-Internal-Api-Key", KEY)
                .retrieve()
                .body(PaymentController.SplitLineResponse[].class);
        assertEquals(1, stored.length);
        assertFalse(stored[0].splitApplied());
        assertTrue(stored[0].reason().contains("vendedores sin vincular, split omitido"));
        assertTrue(stored[0].reason().contains("seller-1"));
        assertEquals("CATEGORY", stored[0].commissionSource());
        assertEquals(0, stored[0].commissionArs().compareTo(new BigDecimal("4000.00")));
        assertEquals(0, stored[0].sellerAmountArs().compareTo(new BigDecimal("96000.00")));
        assertTrue(stored[0].mpUserId() == null);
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
