package com.marketplace.payment.api;

import com.marketplace.payment.gateway.MercadoPagoMovementsGateway;
import com.marketplace.payment.gateway.MercadoPagoMovementsGateway.Movement;
import com.marketplace.payment.model.Payment;
import com.marketplace.payment.model.PaymentMethod;
import com.marketplace.payment.model.PaymentStatus;
import com.marketplace.payment.model.Refund;
import com.marketplace.payment.repository.PaymentRepository;
import com.marketplace.payment.repository.ReconciliationReportRepository;
import com.marketplace.payment.repository.RefundRepository;
import com.marketplace.payment.reconciliation.ReconciliationScheduler;
import com.marketplace.payment.service.ReconciliationService;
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

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.marketplace.payment.gateway.MercadoPagoMovementsGateway.ART;
import static com.marketplace.payment.gateway.MercadoPagoMovementsGateway.PAYMENT;
import static com.marketplace.payment.gateway.MercadoPagoMovementsGateway.REFUND;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ReconciliationFlowIntegrationTest {

    @LocalServerPort int port;
    @Value("${internal.api-key}") String internalKey;

    @Autowired FakeMovements gateway;
    @Autowired PaymentRepository payments;
    @Autowired RefundRepository refunds;
    @Autowired ReconciliationReportRepository reports;
    @Autowired ReconciliationScheduler scheduler;

    RestClient http;
    LocalDate date;
    Instant noon;

    @TestConfiguration
    static class Fakes {

        @Bean
        @Primary
        FakeMovements fakeMovements() {
            return new FakeMovements();
        }
    }

    static class FakeMovements implements MercadoPagoMovementsGateway {

        final Map<LocalDate, List<Movement>> byDate = new HashMap<>();
        final List<LocalDate> requested = new ArrayList<>();
        RuntimeException failure;

        @Override
        public List<Movement> movementsFor(LocalDate date) {
            requested.add(date);
            if (failure != null) {
                throw failure;
            }
            return byDate.getOrDefault(date, List.of());
        }

        void put(LocalDate date, Movement... movements) {
            byDate.put(date, List.of(movements));
        }

        void reset() {
            byDate.clear();
            requested.clear();
            failure = null;
        }
    }

    @BeforeEach
    void setUp() {
        http = RestClient.builder().baseUrl("http://localhost:" + port).build();
        date = LocalDate.now(ART).minusDays(1);
        noon = date.atTime(12, 0).atZone(ART).toInstant();
        gateway.reset();
        reports.deleteAll();
        refunds.deleteAll();
        payments.deleteAll();
    }

    @Test
    void matchesWhenLocalAndProviderMovementsAgree() {
        approvedPayment("pay-1", "100000.00", noon);
        approvedPayment("pay-2", "489990.00", noon.plusSeconds(60));
        confirmedRefund("reemb-1", "10000.00", noon.plusSeconds(120));
        gateway.put(date,
                new Movement("pay-1", PAYMENT, new BigDecimal("100000.00"), noon),
                new Movement("pay-2", PAYMENT, new BigDecimal("489990.00"), noon),
                new Movement("reemb-1", REFUND, new BigDecimal("10000.00"), noon));

        ReconciliationService.ReconciliationResponse response = run(date.toString());

        assertEquals(date.toString(), response.date());
        assertEquals("MATCH", response.status());
        assertEquals(0, response.localTotalArs().compareTo(new BigDecimal("579990.00")));
        assertEquals(0, response.providerTotalArs().compareTo(new BigDecimal("579990.00")));
        assertEquals(0, response.differenceArs().compareTo(BigDecimal.ZERO.setScale(2)));
        assertEquals(3, response.localMovements());
        assertEquals(3, response.providerMovements());
        assertEquals(0, response.missingInProvider());
        assertEquals(0, response.missingInLocal());
        assertEquals(1, response.attempts());
        assertNull(response.lastError());
        assertNotNull(response.generatedAt());
        assertEquals(List.of(date), gateway.requested);
    }

    @Test
    void detectsAmountDifferenceBetweenLocalAndProvider() {
        approvedPayment("pay-1", "100000.00", noon);
        gateway.put(date, new Movement("pay-1", PAYMENT, new BigDecimal("95000.00"), noon));

        ReconciliationService.ReconciliationResponse response = run(date.toString());

        assertEquals("DIFFERENCE", response.status());
        assertEquals(0, response.localTotalArs().compareTo(new BigDecimal("100000.00")));
        assertEquals(0, response.providerTotalArs().compareTo(new BigDecimal("95000.00")));
        assertEquals(0, response.differenceArs().compareTo(new BigDecimal("5000.00")));
        assertEquals(1, response.missingInProvider());
        assertEquals(1, response.missingInLocal());
        assertEquals(1, response.attempts());
    }

    @Test
    void detectsMovementsMissingInProviderOrInLocal() {
        approvedPayment("pay-local", "50000.00", noon);
        approvedPayment("pay-shared", "20000.00", noon);
        gateway.put(date,
                new Movement("pay-shared", PAYMENT, new BigDecimal("20000.00"), noon),
                new Movement("pay-provider", PAYMENT, new BigDecimal("30000.00"), noon));

        ReconciliationService.ReconciliationResponse response = run(date.toString());

        assertEquals("DIFFERENCE", response.status());
        assertEquals(0, response.localTotalArs().compareTo(new BigDecimal("70000.00")));
        assertEquals(0, response.providerTotalArs().compareTo(new BigDecimal("50000.00")));
        assertEquals(0, response.differenceArs().compareTo(new BigDecimal("20000.00")));
        assertEquals(1, response.missingInProvider());
        assertEquals(1, response.missingInLocal());
        assertEquals(2, response.localMovements());
        assertEquals(2, response.providerMovements());
    }

    @Test
    void recordsFailedReportWhenProviderDoesNotRespond() {
        approvedPayment("pay-1", "100000.00", noon);
        gateway.failure = new IllegalStateException("Mercado Pago no responde");

        ReconciliationService.ReconciliationResponse response = run(date.toString());

        assertEquals("FAILED", response.status());
        assertEquals(0, response.localTotalArs().compareTo(new BigDecimal("100000.00")));
        assertNull(response.providerTotalArs());
        assertNull(response.differenceArs());
        assertEquals(1, response.localMovements());
        assertEquals(0, response.providerMovements());
        assertEquals(1, response.attempts());
        assertEquals("Mercado Pago no responde", response.lastError());
        assertEquals(1, reports.count());
    }

    @Test
    void retriesFailedReportOnSameRowAndIsIdempotentForCompletedReports() {
        approvedPayment("pay-1", "100000.00", noon);
        gateway.failure = new IllegalStateException("timeout");
        ReconciliationService.ReconciliationResponse failed = run(date.toString());
        assertEquals("FAILED", failed.status());

        gateway.failure = null;
        gateway.put(date, new Movement("pay-1", PAYMENT, new BigDecimal("100000.00"), noon));
        ReconciliationService.ReconciliationResponse recovered = run(date.toString());

        assertEquals(failed.date(), recovered.date());
        assertEquals(1, reports.count());
        assertEquals("MATCH", recovered.status());
        assertEquals(2, recovered.attempts());
        assertNull(recovered.lastError());
        assertEquals(2, gateway.requested.size());

        int previousCalls = gateway.requested.size();
        ReconciliationService.ReconciliationResponse replay = run(date.toString());
        assertEquals(recovered.date(), replay.date());
        assertEquals(recovered.status(), replay.status());
        assertEquals(recovered.attempts(), replay.attempts());
        assertEquals(recovered.differenceArs(), replay.differenceArs());
        assertTrue(Math.abs(java.time.Duration.between(recovered.generatedAt(),
                replay.generatedAt()).toNanos()) < 1_000_000);
        assertEquals(previousCalls, gateway.requested.size());
    }

    @Test
    void runsYesterdayForScheduledExecution() {
        approvedPayment("pay-1", "75000.00", noon);
        gateway.put(date, new Movement("pay-1", PAYMENT, new BigDecimal("75000.00"), noon));

        scheduler.reconcileYesterday();

        assertEquals(List.of(date), gateway.requested);
        ReconciliationService.ReconciliationResponse response = get(date.toString());
        assertEquals("MATCH", response.status());
        assertEquals(0, response.localTotalArs().compareTo(new BigDecimal("75000.00")));
    }

    @Test
    void protectsEndpointsAndValidatesInputs() {
        assertEquals(401, rawRun(null, null));
        assertEquals(401, rawRun("clave-invalida-1234567890123456", date.toString()));
        assertEquals(401, rawGet("/api/v1/payments/internal/reconciliation", null));
        assertEquals(401, rawGet("/api/v1/payments/internal/reconciliation/" + date, null));
        assertEquals(400, rawRun(internalKey, "no-es-fecha"));
        assertEquals(400, rawRun(internalKey, date.plusDays(2).toString()));
        assertEquals(404, rawGet("/api/v1/payments/internal/reconciliation/" + date, internalKey));

        approvedPayment("pay-1", "10000.00", noon);
        gateway.put(date, new Movement("pay-1", PAYMENT, new BigDecimal("10000.00"), noon));
        run(date.toString());
        LocalDate older = date.minusDays(1);
        gateway.put(older, new Movement("pay-old", PAYMENT, new BigDecimal("20000.00"),
                older.atTime(12, 0).atZone(ART).toInstant()));
        run(older.toString());

        ReconciliationService.ReconciliationResponse[] list = http.get()
                .uri("/api/v1/payments/internal/reconciliation")
                .header("X-Internal-Api-Key", internalKey)
                .retrieve()
                .body(ReconciliationService.ReconciliationResponse[].class);
        assertNotNull(list);
        assertEquals(2, list.length);
        assertEquals(date.toString(), list[0].date());
        assertEquals(older.toString(), list[1].date());
    }

    private void approvedPayment(String id, String amount, Instant createdAt) {
        Payment payment = new Payment(id, "order-" + id, "ana@example.com",
                PaymentMethod.MERCADO_PAGO, PaymentStatus.APPROVED,
                new BigDecimal(amount), createdAt);
        payments.save(payment);
    }

    private void confirmedRefund(String id, String amount, Instant resolvedAt) {
        Refund refund = new Refund(id, "pay-1", "order-pay-1", "return-" + id,
                "idem-" + id, "ana@example.com", "devolución",
                PaymentMethod.MERCADO_PAGO, new BigDecimal(amount), resolvedAt);
        refund.markRefunded("reemb-" + id, resolvedAt);
        refunds.save(refund);
    }

    private ReconciliationService.ReconciliationResponse run(String date) {
        var spec = http.post().uri(uri -> {
            var builder = uri.path("/api/v1/payments/internal/reconciliation/run");
            if (date != null) {
                builder.queryParam("date", date);
            }
            return builder.build();
        }).header("X-Internal-Api-Key", internalKey);
        return spec.retrieve().body(ReconciliationService.ReconciliationResponse.class);
    }

    private ReconciliationService.ReconciliationResponse get(String date) {
        return http.get()
                .uri("/api/v1/payments/internal/reconciliation/" + date)
                .header("X-Internal-Api-Key", internalKey)
                .retrieve()
                .body(ReconciliationService.ReconciliationResponse.class);
    }

    private int rawRun(String key, String date) {
        var spec = http.post().uri(uri -> {
            var builder = uri.path("/api/v1/payments/internal/reconciliation/run");
            if (date != null) {
                builder.queryParam("date", date);
            }
            return builder.build();
        });
        if (key != null) {
            spec = spec.header("X-Internal-Api-Key", key);
        }
        return spec.exchange((request, response) -> response.getStatusCode().value());
    }

    private int rawGet(String path, String key) {
        var spec = http.get().uri(path);
        if (key != null) {
            spec = spec.header("X-Internal-Api-Key", key);
        }
        return spec.exchange((request, response) -> response.getStatusCode().value());
    }
}
