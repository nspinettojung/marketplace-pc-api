package com.marketplace.backoffice.api;

import com.marketplace.backoffice.invoice.InvoiceClient;
import com.marketplace.backoffice.invoice.InvoiceSnapshot;
import com.marketplace.backoffice.order.OrderClient;
import com.marketplace.backoffice.order.OrderSnapshot;
import com.marketplace.backoffice.report.SummaryReport;
import com.marketplace.backoffice.report.TopProductReport;
import com.marketplace.backoffice.report.TopSellerReport;
import com.marketplace.backoffice.seller.SellerClient;
import com.marketplace.backoffice.seller.SellerSnapshot;
import com.marketplace.backoffice.settlement.SettlementClient;
import com.marketplace.backoffice.settlement.SettlementSnapshot;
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

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.main.allow-bean-definition-overriding=true")
class BackofficeReportIntegrationTest {

    private static final String KEY = "clave-interna-para-desarrollo-1234567890";
    private static final String JANUARY = "?from=2026-01-01&to=2026-01-31";

    @LocalServerPort int port;

    @Autowired FakeOrders orders;
    @Autowired FakeInvoices invoices;
    @Autowired FakeSellers sellers;
    @Autowired FakeSettlements settlements;

    RestClient http;

    @TestConfiguration
    static class Fakes {

        @Bean
        @Primary
        FakeOrders orderClient() {
            return new FakeOrders();
        }

        @Bean
        @Primary
        FakeInvoices invoiceClient() {
            return new FakeInvoices();
        }

        @Bean
        @Primary
        FakeSellers sellerClient() {
            return new FakeSellers();
        }

        @Bean
        @Primary
        FakeSettlements settlementClient() {
            return new FakeSettlements();
        }
    }

    static class FakeOrders implements OrderClient {

        private final List<OrderSnapshot> all = new ArrayList<>();
        boolean failing;

        @Override
        public List<OrderSnapshot> report(Instant from, Instant to) {
            if (failing) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                        "el servicio de órdenes no está disponible");
            }
            return all.stream()
                    .filter(order -> !order.createdAt().isBefore(from))
                    .filter(order -> !order.createdAt().isAfter(to))
                    .toList();
        }
    }

    static class FakeInvoices implements InvoiceClient {

        private final List<InvoiceSnapshot> all = new ArrayList<>();
        boolean failing;

        @Override
        public List<InvoiceSnapshot> report(Instant from, Instant to, String type) {
            if (failing) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                        "el servicio de facturación no está disponible");
            }
            return all.stream()
                    .filter(invoice -> type == null || type.equals(invoice.type()))
                    .filter(invoice -> !invoice.issuedAt().isBefore(from))
                    .filter(invoice -> !invoice.issuedAt().isAfter(to))
                    .toList();
        }
    }

    static class FakeSellers implements SellerClient {

        private final List<SellerSnapshot> all = new ArrayList<>();

        @Override
        public List<SellerSnapshot> byIds(Collection<String> ids) {
            return all.stream().filter(seller -> ids.contains(seller.id())).toList();
        }
    }

    static class FakeSettlements implements SettlementClient {

        BigDecimal eligibleTotalArs = new BigDecimal("50000");
        boolean failing;

        @Override
        public SettlementSnapshot settlement(Instant from, Instant to) {
            if (failing) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                        "el servicio de órdenes no está disponible");
            }
            return new SettlementSnapshot(15, List.of(), eligibleTotalArs);
        }
    }

    @BeforeEach
    void setUp() {
        http = RestClient.builder().baseUrl("http://localhost:" + port).build();
        orders.all.clear();
        orders.failing = false;
        invoices.all.clear();
        invoices.failing = false;
        sellers.all.clear();
        settlements.eligibleTotalArs = new BigDecimal("50000");
        settlements.failing = false;

        orders.all.add(order("order-1", "2026-01-10T12:00:00Z", "PAID", "100000",
                subOrder("sub-1", "seller-1", "PAID", "60000", "cpu-1", "Ryzen 5 7600", "60000", 1),
                subOrder("sub-2", "seller-2", "PAID", "40000", "gpu-1", "RTX 5070", "20000", 2)));
        orders.all.add(order("order-2", "2026-01-11T12:00:00Z", "DELIVERED", "50000",
                subOrder("sub-3", "seller-1", "DELIVERED", "50000", "cpu-1", "Ryzen 5 7600",
                        "50000", 1)));
        orders.all.add(order("order-3", "2026-01-12T12:00:00Z", "PENDING_PAYMENT", "30000",
                subOrder("sub-4", "seller-1", "PENDING_PAYMENT", "30000", "ram-1", "RAM 32GB",
                        "30000", 1)));
        orders.all.add(order("order-4", "2026-01-13T12:00:00Z", "CANCELLED", "20000",
                subOrder("sub-5", "seller-2", "CANCELLED", "20000", "gpu-1", "RTX 5070",
                        "20000", 1)));
        orders.all.add(order("order-out", "2025-12-01T12:00:00Z", "PAID", "25000",
                subOrder("sub-6", "seller-1", "PAID", "25000", "cpu-1", "Ryzen 5 7600",
                        "25000", 1)));

        invoices.all.add(invoice("inv-1", "COMMISSION", "2026-01-10T12:00:00Z", "3000",
                "order-1", "sub-1", "seller-1"));
        invoices.all.add(invoice("inv-2", "COMMISSION", "2026-01-10T12:00:00Z", "2000",
                "order-1", "sub-2", "seller-2"));
        invoices.all.add(invoice("inv-3", "COMMISSION", "2026-01-11T12:00:00Z", "2500",
                "order-2", "sub-3", "seller-1"));
        invoices.all.add(invoice("inv-out", "COMMISSION", "2025-12-01T12:00:00Z", "999",
                "order-out", "sub-6", "seller-1"));

        sellers.all.add(new SellerSnapshot("seller-1", "vendedor1@example.com", "PC Parts SA",
                "30-11111111-1", "APPROVED", Instant.now()));
        sellers.all.add(new SellerSnapshot("seller-2", "vendedor2@example.com", "Tech Store, SRL",
                "30-22222222-2", "APPROVED", Instant.now()));
    }

    @Test
    void summarizesGmvOrdersConversionAndCommission() {
        SummaryReport report = summary(JANUARY);

        assertEquals(0, report.gmvArs().compareTo(new BigDecimal("150000")));
        assertEquals(4, report.ordersTotal());
        assertEquals(2, report.ordersPaid());
        assertEquals(1, report.ordersCancelled());
        assertEquals(1, report.ordersPendingPayment());
        assertEquals(0, report.conversionRate().compareTo(new BigDecimal("0.5000")));
        assertEquals(0, report.commissionArs().compareTo(new BigDecimal("7500")));
        assertEquals(0, report.averageOrderValueArs().compareTo(new BigDecimal("75000")));
        assertEquals(0, report.amountToSettleArs().compareTo(new BigDecimal("50000.00")));
    }

    @Test
    void returnsAllHistoryWithoutDateFilters() {
        SummaryReport report = summary("");

        assertEquals(5, report.ordersTotal());
        assertEquals(3, report.ordersPaid());
        assertEquals(0, report.commissionArs().compareTo(new BigDecimal("8499")));
        assertEquals(0, report.amountToSettleArs().compareTo(new BigDecimal("50000.00")));
    }

    @Test
    void ranksTopProductsByRevenue() {
        TopProductReport[] products = topProducts(JANUARY + "&limit=10");

        assertEquals(2, products.length);
        assertEquals("cpu-1", products[0].productId());
        assertEquals("Ryzen 5 7600", products[0].name());
        assertEquals(2, products[0].quantity());
        assertEquals(0, products[0].revenueArs().compareTo(new BigDecimal("110000")));
        assertEquals("gpu-1", products[1].productId());
        assertEquals(2, products[1].quantity());
        assertEquals(0, products[1].revenueArs().compareTo(new BigDecimal("40000")));

        TopProductReport[] limited = topProducts(JANUARY + "&limit=1");
        assertEquals(1, limited.length);
        assertEquals("cpu-1", limited[0].productId());
    }

    @Test
    void ranksTopSellersWithNamesAndCommission() {
        TopSellerReport[] sellersReport = topSellers(JANUARY + "&limit=10");

        assertEquals(2, sellersReport.length);
        assertEquals("seller-1", sellersReport[0].sellerId());
        assertEquals("PC Parts SA", sellersReport[0].legalName());
        assertEquals(2, sellersReport[0].orders());
        assertEquals(0, sellersReport[0].revenueArs().compareTo(new BigDecimal("110000")));
        assertEquals(0, sellersReport[0].commissionArs().compareTo(new BigDecimal("5500")));
        assertEquals("seller-2", sellersReport[1].sellerId());
        assertEquals("Tech Store, SRL", sellersReport[1].legalName());
        assertEquals(0, sellersReport[1].commissionArs().compareTo(new BigDecimal("2000")));
    }

    @Test
    void exportsCsvWithHeadersEscapingAndFilename() {
        ResponseEntity<String> summary = csv("/api/v1/backoffice/reports/summary.csv" + JANUARY);
        assertEquals(200, summary.getStatusCode().value());
        assertTrue(summary.getHeaders().getContentType().toString().startsWith("text/csv"));
        assertEquals("resumen.csv",
                summary.getHeaders().getContentDisposition().getFilename());
        assertTrue(summary.getBody().startsWith("metrica,valor\n"));
        assertTrue(summary.getBody().contains("gmv_ars,150000.00"));
        assertTrue(summary.getBody().contains("tasa_conversion,0.5000"));
        assertTrue(summary.getBody().contains("a_liquidar,50000.00"));

        ResponseEntity<String> products =
                csv("/api/v1/backoffice/reports/top-products.csv" + JANUARY);
        assertTrue(products.getBody().startsWith("producto_id,nombre,cantidad,ingresos_ars\n"));
        assertTrue(products.getBody().contains("cpu-1,Ryzen 5 7600,2,110000.00"));

        ResponseEntity<String> sellerRows =
                csv("/api/v1/backoffice/reports/top-sellers.csv" + JANUARY);
        assertTrue(sellerRows.getBody()
                .startsWith("vendedor_id,razon_social,ordenes,ingresos_ars,comision_ars\n"));
        assertTrue(sellerRows.getBody().contains(
                "seller-1,PC Parts SA,2,110000.00,5500.00"));
        assertTrue(sellerRows.getBody().contains("\"Tech Store, SRL\""));
    }

    @Test
    void returnsEmptyReportsForRangeWithoutOrders() {
        settlements.eligibleTotalArs = BigDecimal.ZERO;
        String february = "?from=2026-02-01&to=2026-02-28";
        SummaryReport report = summary(february);

        assertEquals(0, report.gmvArs().compareTo(BigDecimal.ZERO));
        assertEquals(0, report.ordersTotal());
        assertEquals(0, report.conversionRate().compareTo(BigDecimal.ZERO));
        assertEquals(0, report.amountToSettleArs().compareTo(BigDecimal.ZERO));
        assertEquals(0, topProducts(february).length);
        assertEquals(0, topSellers(february).length);
    }

    @Test
    void rejectsMissingOrInvalidInternalKey() {
        RawResponse missing = rawGet("/api/v1/backoffice/reports/summary" + JANUARY, null);
        assertEquals(401, missing.status());
        assertTrue(missing.body().contains("se requiere autenticación"));

        assertEquals(401, rawGet("/api/v1/backoffice/reports/summary" + JANUARY, "otra").status());
        String sameLengthDifferentKey = KEY.substring(0, KEY.length() - 1) + "X";
        assertEquals(401, rawGet("/api/v1/backoffice/reports/summary" + JANUARY,
                sameLengthDifferentKey).status());
        assertEquals(401, rawGet("/api/v1/backoffice/reports/summary.csv" + JANUARY, null).status());
    }

    @Test
    void validatesDateRangeLimitAndParameterFormat() {
        assertEquals(400, rawGet(
                "/api/v1/backoffice/reports/summary?from=2026-02-01&to=2026-01-01", KEY).status());
        assertEquals(400, rawGet(
                "/api/v1/backoffice/reports/top-products" + JANUARY + "&limit=0", KEY).status());
        assertEquals(400, rawGet(
                "/api/v1/backoffice/reports/top-sellers" + JANUARY + "&limit=51", KEY).status());
        assertEquals(400, rawGet(
                "/api/v1/backoffice/reports/summary?from=2026-13-01", KEY).status());
    }

    @Test
    void reportsBadGatewayWhenDependencyFails() {
        orders.failing = true;
        assertEquals(502, rawGet("/api/v1/backoffice/reports/summary" + JANUARY, KEY).status());

        orders.failing = false;
        invoices.failing = true;
        assertEquals(502, rawGet("/api/v1/backoffice/reports/summary" + JANUARY, KEY).status());

        invoices.failing = false;
        settlements.failing = true;
        assertEquals(502, rawGet("/api/v1/backoffice/reports/summary" + JANUARY, KEY).status());
    }

    private SummaryReport summary(String query) {
        return http.get()
                .uri("/api/v1/backoffice/reports/summary" + query)
                .header("X-Internal-Api-Key", KEY)
                .retrieve()
                .toEntity(SummaryReport.class)
                .getBody();
    }

    private TopProductReport[] topProducts(String query) {
        TopProductReport[] body = http.get()
                .uri("/api/v1/backoffice/reports/top-products" + query)
                .header("X-Internal-Api-Key", KEY)
                .retrieve()
                .toEntity(TopProductReport[].class)
                .getBody();
        assertNotNull(body);
        return body;
    }

    private TopSellerReport[] topSellers(String query) {
        TopSellerReport[] body = http.get()
                .uri("/api/v1/backoffice/reports/top-sellers" + query)
                .header("X-Internal-Api-Key", KEY)
                .retrieve()
                .toEntity(TopSellerReport[].class)
                .getBody();
        assertNotNull(body);
        return body;
    }

    private ResponseEntity<String> csv(String path) {
        return http.get()
                .uri(path)
                .header("X-Internal-Api-Key", KEY)
                .retrieve()
                .toEntity(String.class);
    }

    private RawResponse rawGet(String path, String key) {
        var spec = http.get().uri(path);
        if (key != null) {
            spec = spec.header("X-Internal-Api-Key", key);
        }
        return spec.exchange((request, response) -> new RawResponse(response.getStatusCode().value(),
                new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8)));
    }

    private OrderSnapshot order(String id, String createdAt, String status, String total,
                                OrderSnapshot.SubOrderSnapshot... subOrders) {
        return new OrderSnapshot(id, "ana@example.com", Instant.parse(createdAt),
                new BigDecimal(total), status, List.of(subOrders));
    }

    private OrderSnapshot.SubOrderSnapshot subOrder(String id, String sellerId, String status,
                                                    String subtotal, String productId, String name,
                                                    String unitPrice, int quantity) {
        return new OrderSnapshot.SubOrderSnapshot(id, sellerId, status, new BigDecimal(subtotal),
                List.of(new OrderSnapshot.ItemSnapshot("offer-" + productId, productId, name,
                        new BigDecimal(unitPrice), quantity,
                        new BigDecimal(unitPrice).multiply(BigDecimal.valueOf(quantity)))));
    }

    private InvoiceSnapshot invoice(String id, String type, String issuedAt, String total,
                                    String orderId, String subOrderId, String sellerId) {
        return new InvoiceSnapshot(id, type, "ISSUED", "A-0002-" + id,
                Instant.parse(issuedAt), "ARS", new BigDecimal(total), orderId, subOrderId,
                sellerId, "vendedor@example.com", "Vendedor SA", "ana@example.com");
    }

    record RawResponse(int status, String body) {
    }
}
