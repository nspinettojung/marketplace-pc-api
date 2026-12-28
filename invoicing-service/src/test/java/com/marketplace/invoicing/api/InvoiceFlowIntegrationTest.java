package com.marketplace.invoicing.api;

import com.marketplace.invoicing.model.Invoice;
import com.marketplace.invoicing.order.OrderClient;
import com.marketplace.invoicing.order.OrderSnapshot;
import com.marketplace.invoicing.repository.InvoiceNumberSequenceRepository;
import com.marketplace.invoicing.repository.InvoiceRepository;
import com.marketplace.invoicing.security.JwtService;
import com.marketplace.invoicing.seller.CommissionProfile;
import com.marketplace.invoicing.seller.SellerClient;
import com.marketplace.invoicing.seller.SellerSnapshot;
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
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClient;

import javax.crypto.SecretKey;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.main.allow-bean-definition-overriding=true")
class InvoiceFlowIntegrationTest {

    private static final String KEY = "clave-interna-para-desarrollo-1234567890";
    private static final String ORDER_ID = "order-1";
    private static final String PAYMENT_ID = "payment-1";

    @LocalServerPort int port;

    @Value("${jwt.secret}") String jwtSecret;

    @Autowired FakeOrder orders;
    @Autowired FakeSeller sellers;
    @Autowired InvoiceRepository invoices;
    @Autowired InvoiceNumberSequenceRepository sequences;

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
        FakeSeller sellerClient(JwtService jwt) {
            return new FakeSeller(jwt);
        }
    }

    static class FakeOrder implements OrderClient {

        private final Map<String, OrderSnapshot> snapshots = new HashMap<>();

        @Override
        public OrderSnapshot order(String orderId) {
            return snapshots.get(orderId);
        }

        void put(OrderSnapshot snapshot) {
            snapshots.put(snapshot.id(), snapshot);
        }

        void reset() {
            snapshots.clear();
        }
    }

    static class FakeSeller implements SellerClient {

        private final JwtService jwt;
        private final Map<String, SellerSnapshot> byId = new HashMap<>();
        private final Map<String, SellerSnapshot> byEmail = new HashMap<>();
        private final Map<String, CommissionProfile> commissions = new HashMap<>();

        FakeSeller(JwtService jwt) {
            this.jwt = jwt;
        }

        @Override
        public SellerSnapshot byId(String sellerId) {
            return byId.get(sellerId);
        }

        @Override
        public CommissionProfile commission(String sellerId, String category) {
            return commissions.get(sellerId + "|" + (category == null ? "" : category));
        }

        @Override
        public SellerSnapshot me(String authorization) {
            if (authorization == null || !authorization.startsWith("Bearer ")) {
                return null;
            }
            try {
                String email = jwt.subjectOf(authorization.substring(7));
                return byEmail.get(email);
            } catch (RuntimeException exception) {
                return null;
            }
        }

        void put(SellerSnapshot seller) {
            byId.put(seller.id(), seller);
            byEmail.put(seller.email(), seller);
        }

        void putCommission(String sellerId, String category, BigDecimal rate, String source) {
            commissions.put(sellerId + "|" + category, new CommissionProfile(rate, source));
        }

        void reset() {
            byId.clear();
            byEmail.clear();
            commissions.clear();
        }
    }

    @BeforeEach
    void setUp() {
        http = RestClient.builder().baseUrl("http://localhost:" + port).build();
        orders.reset();
        sellers.reset();
        invoices.deleteAll();
        sequences.deleteAll();

        sellers.put(new SellerSnapshot("seller-1", "vendedor1@example.com", "PC Parts SA",
                "30-11111111-1", "APPROVED", Instant.now()));
        sellers.put(new SellerSnapshot("seller-2", "vendedor2@example.com", "Tech Store SRL",
                "30-22222222-2", "APPROVED", Instant.now()));
        orders.put(paidOrder(ORDER_ID, "ana@example.com"));
    }

    @Test
    void issuesSaleAndCommissionInvoicesForPaidOrder() {
        InvoiceController.IssueResponse response = issue(ORDER_ID, PAYMENT_ID, KEY);

        assertTrue(response.created());
        assertEquals(4, response.invoices().size());
        assertEquals(4, invoices.count());

        List<InvoiceController.InvoiceResponse> sales = response.invoices().stream()
                .filter(invoice -> "SALE".equals(invoice.type()))
                .toList();
        List<InvoiceController.InvoiceResponse> commissions = response.invoices().stream()
                .filter(invoice -> "COMMISSION".equals(invoice.type()))
                .toList();
        assertEquals(2, sales.size());
        assertEquals(2, commissions.size());

        InvoiceController.InvoiceResponse firstSale = saleOf(sales, "sub-1");
        assertEquals(0, firstSale.totalArs().compareTo(new BigDecimal("100000")));
        assertEquals("PC Parts SA", firstSale.sellerLegalName());
        assertEquals("30-11111111-1", firstSale.sellerCuit());
        assertEquals("ana@example.com", firstSale.buyerEmail());
        assertEquals("ARS", firstSale.currency());
        assertEquals("ISSUED", firstSale.status());
        assertTrue(firstSale.number().startsWith("A-0001-"));
        assertEquals(14, firstSale.cae().length());
        assertEquals(1, firstSale.lines().size());
        assertEquals("CPU Ryzen", firstSale.lines().get(0).description());

        InvoiceController.InvoiceResponse firstCommission = commissionOf(commissions, "sub-1");
        assertEquals(0, firstCommission.totalArs().compareTo(new BigDecimal("5000.00")));
        assertTrue(firstCommission.number().startsWith("A-0002-"));
        assertEquals(0, firstCommission.commissionRate().compareTo(new BigDecimal("0.05")));
        assertTrue(firstCommission.lines().get(0).description().contains("5%"));
    }

    @Test
    void usesCommissionFromSellerServiceWithConfiguredFallback() {
        sellers.putCommission("seller-1", "CPU", new BigDecimal("0.0300"), "SELLER");
        sellers.putCommission("seller-2", "GPU", new BigDecimal("0.0400"), "CATEGORY");

        InvoiceController.IssueResponse response = issue(ORDER_ID, PAYMENT_ID, KEY);

        List<InvoiceController.InvoiceResponse> commissions = response.invoices().stream()
                .filter(invoice -> "COMMISSION".equals(invoice.type()))
                .toList();
        InvoiceController.InvoiceResponse first = commissionOf(commissions, "sub-1");
        InvoiceController.InvoiceResponse second = commissionOf(commissions, "sub-2");
        assertEquals(0, first.commissionRate().compareTo(new BigDecimal("0.0300")));
        assertEquals(0, first.totalArs().compareTo(new BigDecimal("3000.00")));
        assertTrue(first.lines().get(0).description().contains("3%"));
        assertEquals(0, second.commissionRate().compareTo(new BigDecimal("0.0400")));
        assertEquals(0, second.totalArs().compareTo(new BigDecimal("2000.00")));
        assertTrue(second.lines().get(0).description().contains("4%"));
    }

    @Test
    void reissuesIdempotently() {
        InvoiceController.IssueResponse first = issue(ORDER_ID, PAYMENT_ID, KEY);
        InvoiceController.IssueResponse second = issue(ORDER_ID, PAYMENT_ID, KEY);

        assertTrue(first.created());
        assertFalse(second.created());
        assertEquals(4, second.invoices().size());
        assertEquals(ids(first), ids(second));
        assertEquals(4, invoices.count());
    }

    @Test
    void rejectsIssueForUnpaidOrder() {
        orders.put(new OrderSnapshot(ORDER_ID, "ana@example.com", Instant.now(),
                new BigDecimal("150000"), "PENDING_PAYMENT", subOrders()));

        RawResponse response = postIssue(ORDER_ID, PAYMENT_ID, KEY);

        assertEquals(409, response.status());
        assertEquals(0, invoices.count());
    }

    @Test
    void rejectsIssueWithoutValidInternalKey() {
        assertEquals(401, postIssue(ORDER_ID, PAYMENT_ID, null).status());
        assertEquals(401, postIssue(ORDER_ID, PAYMENT_ID, "otra-clave").status());

        RawResponse missingOrder = postIssue("no-existe", PAYMENT_ID, KEY);
        assertEquals(404, missingOrder.status());
        assertEquals(0, invoices.count());
    }

    @Test
    void buyerListsAndDownloadsOnlyOwnSaleInvoices() {
        issue(ORDER_ID, PAYMENT_ID, KEY);

        List<InvoiceController.InvoiceResponse> own = buyerInvoices("ana@example.com", ORDER_ID);
        assertEquals(2, own.size());
        assertTrue(own.stream().allMatch(invoice -> "SALE".equals(invoice.type())));

        InvoiceController.InvoiceResponse sale = own.get(0);
        assertEquals(200, getInvoice(sale.id(), "ana@example.com").status());
        assertEquals(403, getInvoice(sale.id(), "beto@example.com").status());

        ResponseEntity<byte[]> pdf = getPdf(sale.id(), "ana@example.com");
        assertEquals(200, pdf.getStatusCode().value());
        assertEquals(MediaType.APPLICATION_PDF, pdf.getHeaders().getContentType());
        assertNotNull(pdf.getBody());
        assertTrue(pdf.getBody().length > 100);
        assertTrue(new String(pdf.getBody(), 0, 4, StandardCharsets.US_ASCII)
                .startsWith("%PDF"));

        String commissionId = invoices.findByOrderIdOrderByTypeAscSubOrderIdAsc(ORDER_ID).stream()
                .filter(invoice -> invoice.getType().name().equals("COMMISSION"))
                .findFirst()
                .map(Invoice::getId)
                .orElseThrow();
        assertEquals(403, getInvoice(commissionId, "ana@example.com").status());
        assertEquals(403, getPdfRaw(commissionId, "ana@example.com").status());
    }

    @Test
    void forbidsBuyerToListAnotherBuyersOrder() {
        assertEquals(403, buyerInvoicesRaw("beto@example.com", ORDER_ID).status());
        assertEquals(400, buyerInvoicesRaw("ana@example.com", "orden con espacios").status());
        assertEquals(400, buyerInvoicesRaw("ana@example.com", "o".repeat(129)).status());
    }

    @Test
    void sellerListsAndDownloadsOwnSaleAndCommissionInvoices() {
        issue(ORDER_ID, PAYMENT_ID, KEY);

        InvoiceController.InvoicePageResponse page = sellerInvoices("vendedor1@example.com", 0, 20);
        assertEquals(2, page.total());
        assertEquals(2, page.items().size());
        assertTrue(page.items().stream().anyMatch(invoice -> "SALE".equals(invoice.type())));
        assertTrue(page.items().stream().anyMatch(invoice -> "COMMISSION".equals(invoice.type())));

        InvoiceController.InvoiceResponse sale = page.items().stream()
                .filter(invoice -> "SALE".equals(invoice.type()))
                .findFirst()
                .orElseThrow();
        InvoiceController.InvoiceResponse commission = page.items().stream()
                .filter(invoice -> "COMMISSION".equals(invoice.type()))
                .findFirst()
                .orElseThrow();

        assertEquals(200, getInvoice(sale.id(), "vendedor1@example.com").status());
        assertEquals(200, getInvoice(commission.id(), "vendedor1@example.com").status());
        assertEquals(200, getPdf(commission.id(), "vendedor1@example.com").getStatusCode().value());

        assertEquals(403, getInvoice(sale.id(), "vendedor2@example.com").status());
        assertEquals(403, sellerInvoicesRaw("comprador@example.com", 0, 20).status());
    }

    @Test
    void validatesPaginationForSellerInvoices() {
        issue(ORDER_ID, PAYMENT_ID, KEY);

        InvoiceController.InvoicePageResponse first =
                sellerInvoices("vendedor1@example.com", 0, 1);
        InvoiceController.InvoicePageResponse second =
                sellerInvoices("vendedor1@example.com", 1, 1);
        assertEquals(1, first.items().size());
        assertEquals(2, first.total());
        assertEquals(1, second.items().size());

        assertEquals(400, sellerInvoicesRaw("vendedor1@example.com", -1, 20).status());
        assertEquals(400, sellerInvoicesRaw("vendedor1@example.com", 0, 0).status());
        assertEquals(400, sellerInvoicesRaw("vendedor1@example.com", 0, 101).status());
    }

    @Test
    void reportsInvoicesWithinRangeForInternalClient() {
        issue(ORDER_ID, PAYMENT_ID, KEY);
        Instant from = Instant.now().minusSeconds(3600);
        Instant to = Instant.now().plusSeconds(3600);

        RawResponse commissions = getReport(from, to, "COMMISSION", KEY);
        assertEquals(200, commissions.status());
        assertTrue(commissions.body().contains("\"type\":\"COMMISSION\""));
        assertFalse(commissions.body().contains("\"type\":\"SALE\""));

        RawResponse all = getReport(from, to, null, KEY);
        assertEquals(200, all.status());
        assertTrue(all.body().contains("\"type\":\"SALE\""));
        assertTrue(all.body().contains("\"type\":\"COMMISSION\""));

        RawResponse empty = getReport(from.minusSeconds(7200), from.minusSeconds(3600), null, KEY);
        assertEquals(200, empty.status());
        assertEquals("[]", empty.body());

        assertEquals(401, getReport(from, to, null, "otra-clave").status());
        assertEquals(400, getReport(from, to, "OTRO", KEY).status());
        assertEquals(400, getReport(to, from, null, KEY).status());
    }

    @Test
    void requiresAuthenticationWithUniformBody() {
        RawResponse page = get("/api/v1/invoices/me", null);
        assertEquals(401, page.status());
        assertTrue(page.body().contains("\"status\":401"));
        assertTrue(page.body().contains("\"message\":\"se requiere autenticación\""));

        assertEquals(401, get("/api/v1/invoices/" + ORDER_ID, null).status());
        assertEquals(401, get("/api/v1/invoices/orders/" + ORDER_ID, null).status());
        assertEquals(404, getInvoice("no-existe", "ana@example.com").status());
    }

    private InvoiceController.IssueResponse issue(String orderId, String paymentId, String key) {
        return http.post()
                .uri("/api/v1/invoices/internal/issue")
                .header("X-Internal-Api-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .body(new InvoiceController.IssueRequest(orderId, paymentId))
                .retrieve()
                .toEntity(InvoiceController.IssueResponse.class)
                .getBody();
    }

    private RawResponse postIssue(String orderId, String paymentId, String key) {        var spec = http.post().uri("/api/v1/invoices/internal/issue");
        if (key != null) {
            spec = spec.header("X-Internal-Api-Key", key);
        }
        return spec.contentType(MediaType.APPLICATION_JSON)
                .body(new InvoiceController.IssueRequest(orderId, paymentId))
                .exchange((request, response) -> new RawResponse(response.getStatusCode().value(),
                        new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8)));
    }

    private List<InvoiceController.InvoiceResponse> buyerInvoices(String email, String orderId) {
        InvoiceController.InvoiceResponse[] body = http.get()
                .uri("/api/v1/invoices/orders/{orderId}", orderId)
                .header("Authorization", "Bearer " + token(email))
                .retrieve()
                .toEntity(InvoiceController.InvoiceResponse[].class)
                .getBody();
        return body == null ? List.of() : List.of(body);
    }

    private RawResponse buyerInvoicesRaw(String email, String orderId) {
        return http.get()
                .uri("/api/v1/invoices/orders/{orderId}", orderId)
                .header("Authorization", "Bearer " + token(email))
                .exchange((request, response) -> new RawResponse(response.getStatusCode().value(),
                        new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8)));
    }

    private InvoiceController.InvoicePageResponse sellerInvoices(String email, int page, int size) {
        return http.get()
                .uri(uri -> uri.path("/api/v1/invoices/me")
                        .queryParam("page", page)
                        .queryParam("size", size)
                        .build())
                .header("Authorization", "Bearer " + token(email))
                .retrieve()
                .toEntity(InvoiceController.InvoicePageResponse.class)
                .getBody();
    }

    private RawResponse sellerInvoicesRaw(String email, int page, int size) {
        return http.get()
                .uri(uri -> uri.path("/api/v1/invoices/me")
                        .queryParam("page", page)
                        .queryParam("size", size)
                        .build())
                .header("Authorization", "Bearer " + token(email))
                .exchange((request, response) -> new RawResponse(response.getStatusCode().value(),
                        new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8)));
    }

    private RawResponse getInvoice(String invoiceId, String email) {
        return http.get()
                .uri("/api/v1/invoices/{id}", invoiceId)
                .header("Authorization", "Bearer " + token(email))
                .exchange((request, response) -> new RawResponse(response.getStatusCode().value(),
                        new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8)));
    }

    private ResponseEntity<byte[]> getPdf(String invoiceId, String email) {
        return http.get()
                .uri("/api/v1/invoices/{id}/pdf", invoiceId)
                .header("Authorization", "Bearer " + token(email))
                .retrieve()
                .toEntity(byte[].class);
    }

    private RawResponse getPdfRaw(String invoiceId, String email) {
        return http.get()
                .uri("/api/v1/invoices/{id}/pdf", invoiceId)
                .header("Authorization", "Bearer " + token(email))
                .exchange((request, response) -> new RawResponse(response.getStatusCode().value(),
                        new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8)));
    }

    private RawResponse getReport(Instant from, Instant to, String type, String key) {
        var spec = http.get()
                .uri(uri -> {
                    uri.path("/api/v1/invoices/internal/report")
                            .queryParam("from", from.toString())
                            .queryParam("to", to.toString());
                    if (type != null) {
                        uri.queryParam("type", type);
                    }
                    return uri.build();
                });
        if (key != null) {
            spec = spec.header("X-Internal-Api-Key", key);
        }
        return spec.exchange((request, response) -> new RawResponse(response.getStatusCode().value(),
                new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8)));
    }

    private RawResponse get(String path, String email) {
        var spec = http.get().uri(path);
        if (email != null) {
            spec = spec.header("Authorization", "Bearer " + token(email));
        }
        return spec.exchange((request, response) -> new RawResponse(response.getStatusCode().value(),
                new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8)));
    }

    private InvoiceController.InvoiceResponse saleOf(
            List<InvoiceController.InvoiceResponse> invoices, String subOrderId) {
        return invoices.stream()
                .filter(invoice -> subOrderId.equals(invoice.subOrderId()))
                .findFirst()
                .orElseThrow();
    }

    private InvoiceController.InvoiceResponse commissionOf(
            List<InvoiceController.InvoiceResponse> invoices, String subOrderId) {
        return invoices.stream()
                .filter(invoice -> subOrderId.equals(invoice.subOrderId()))
                .findFirst()
                .orElseThrow();
    }

    private List<String> ids(InvoiceController.IssueResponse response) {
        return response.invoices().stream().map(InvoiceController.InvoiceResponse::id).sorted().toList();
    }

    private OrderSnapshot paidOrder(String orderId, String buyerEmail) {
        return new OrderSnapshot(orderId, buyerEmail, Instant.now(), new BigDecimal("150000"),
                "PAID", subOrders());
    }

    private List<OrderSnapshot.SubOrderSnapshot> subOrders() {
        return List.of(
                new OrderSnapshot.SubOrderSnapshot("sub-1", "seller-1", "PAID",
                        new BigDecimal("100000"),
                        List.of(new OrderSnapshot.ItemSnapshot("offer-1", "cpu-1", "CPU Ryzen",
                                new BigDecimal("100000"), 1, new BigDecimal("100000"))), "CPU"),
                new OrderSnapshot.SubOrderSnapshot("sub-2", "seller-2", "PAID",
                        new BigDecimal("50000"),
                        List.of(new OrderSnapshot.ItemSnapshot("offer-2", "gpu-1", "GPU RTX",
                                new BigDecimal("50000"), 1, new BigDecimal("50000"))), "GPU"));
    }

    private String token(String email) {
        SecretKey key = Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8));
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(email)
                .claim("role", "BUYER")
                .issuedAt(java.util.Date.from(now))
                .expiration(java.util.Date.from(now.plusSeconds(3600)))
                .signWith(key)
                .compact();
    }

    record RawResponse(int status, String body) {
    }
}
