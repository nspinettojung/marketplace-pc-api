package com.marketplace.payment.service;

import com.marketplace.payment.gateway.MercadoPagoMovementsGateway;
import com.marketplace.payment.gateway.MercadoPagoMovementsGateway.Movement;
import com.marketplace.payment.model.Payment;
import com.marketplace.payment.model.PaymentMethod;
import com.marketplace.payment.model.PaymentStatus;
import com.marketplace.payment.model.ReconciliationReport;
import com.marketplace.payment.model.ReconciliationStatus;
import com.marketplace.payment.model.Refund;
import com.marketplace.payment.model.RefundStatus;
import com.marketplace.payment.repository.PaymentRepository;
import com.marketplace.payment.repository.ReconciliationReportRepository;
import com.marketplace.payment.repository.RefundRepository;
import com.marketplace.security.InternalApiKeys;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Conciliación diaria de movimientos de Mercado Pago contra los pagos y reembolsos locales.
 * Un reporte exitoso o con diferencia es inmutable por fecha; uno FAILED se reintenta
 * sobre la misma fila, de modo que la ejecución es idempotente.
 */
@Service
public class ReconciliationService {

    private static final Logger log = LoggerFactory.getLogger(ReconciliationService.class);

    private final ReconciliationReportRepository reports;
    private final PaymentRepository payments;
    private final RefundRepository refunds;
    private final MercadoPagoMovementsGateway gateway;
    private final String internalApiKey;

    public record ReconciliationResponse(String date, String status, BigDecimal localTotalArs,
                                         BigDecimal providerTotalArs, BigDecimal differenceArs,
                                         int localMovements, int providerMovements,
                                         int missingInProvider, int missingInLocal,
                                         int attempts, String lastError, Instant generatedAt) {
    }

    private record MovementKey(String reference, String type, BigDecimal amountArs) {
    }

    public ReconciliationService(ReconciliationReportRepository reports,
                                 PaymentRepository payments, RefundRepository refunds,
                                 MercadoPagoMovementsGateway gateway,
                                 @org.springframework.beans.factory.annotation.Value("${internal.api-key}")
                                 String internalApiKey) {
        this.reports = reports;
        this.payments = payments;
        this.refunds = refunds;
        this.gateway = gateway;
        this.internalApiKey = internalApiKey;
    }

    @Transactional
    public ReconciliationResponse run(String apiKey, String rawDate) {
        requireInternalKey(apiKey);
        LocalDate date = parseDate(rawDate);

        ReconciliationReport report = reports.findByReportDate(date).orElse(null);
        if (report != null && report.getStatus() != ReconciliationStatus.FAILED) {
            return toResponse(report);
        }

        Instant now = Instant.now();
        List<Movement> local = localMovements(date);
        BigDecimal localTotal = signedTotal(local);
        if (report == null) {
            report = new ReconciliationReport(UUID.randomUUID().toString(), date,
                    localTotal, local.size(), now);
        } else {
            report.updateLocal(localTotal, local.size());
        }

        try {
            List<Movement> provider = gateway.movementsFor(date);
            BigDecimal providerTotal = signedTotal(provider);
            BigDecimal difference = localTotal.subtract(providerTotal).setScale(2, RoundingMode.HALF_UP);
            Map<MovementKey, Integer> missingInProvider = diff(local, provider);
            Map<MovementKey, Integer> missingInLocal = diff(provider, local);
            report.recordSuccess(providerTotal, difference, provider.size(),
                    missingInProvider.values().stream().mapToInt(Integer::intValue).sum(),
                    missingInLocal.values().stream().mapToInt(Integer::intValue).sum(),
                    Instant.now());
            if (report.getStatus() == ReconciliationStatus.DIFFERENCE) {
                log.warn("conciliación {} con diferencia {} ARS", date, difference);
            }
        } catch (RuntimeException exception) {
            report.recordFailure(message(exception), Instant.now());
            log.warn("conciliación {} falló por el proveedor: {}", date, report.getLastError());
        }
        return toResponse(reports.save(report));
    }

    @Transactional(readOnly = true)
    public ReconciliationResponse get(String apiKey, String rawDate) {
        requireInternalKey(apiKey);
        LocalDate date = parseDate(rawDate);
        ReconciliationReport report = reports.findByReportDate(date)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "reporte de conciliación no encontrado"));
        return toResponse(report);
    }

    @Transactional(readOnly = true)
    public List<ReconciliationResponse> list(String apiKey) {
        requireInternalKey(apiKey);
        return reports.findAllByOrderByReportDateDesc().stream().map(this::toResponse).toList();
    }

    public void scheduledRun() {
        try {
            ReconciliationResponse response = run(internalApiKey, null);
            if (response.status().equals(ReconciliationStatus.FAILED.name())) {
                log.warn("conciliación programada {} quedó FAILED: {}", response.date(),
                        response.lastError());
            }
        } catch (RuntimeException exception) {
            log.warn("conciliación programada falló: {}", message(exception));
        }
    }

    private List<Movement> localMovements(LocalDate date) {
        Instant from = MercadoPagoMovementsGateway.startOfDay(date);
        Instant to = MercadoPagoMovementsGateway.startOfNextDay(date);
        List<Movement> movements = new ArrayList<>();
        for (Payment payment : payments.findByStatusAndMethodAndCreatedAtBetween(
                PaymentStatus.APPROVED, PaymentMethod.MERCADO_PAGO, from, to)) {
            movements.add(new Movement(payment.getId(), MercadoPagoMovementsGateway.PAYMENT,
                    payment.getAmountArs(), payment.getCreatedAt()));
        }
        for (Refund refund : refunds.findByStatusAndMethodAndResolvedAtBetween(
                RefundStatus.REFUNDED, PaymentMethod.MERCADO_PAGO, from, to)) {
            Instant occurredAt = refund.getResolvedAt() == null
                    ? refund.getCreatedAt() : refund.getResolvedAt();
            movements.add(new Movement(refund.getId(), MercadoPagoMovementsGateway.REFUND,
                    refund.getAmountArs(), occurredAt));
        }
        return movements;
    }

    private BigDecimal signedTotal(List<Movement> movements) {
        BigDecimal total = BigDecimal.ZERO.setScale(2);
        for (Movement movement : movements) {
            BigDecimal amount = movement.amountArs() == null
                    ? BigDecimal.ZERO : movement.amountArs();
            total = MercadoPagoMovementsGateway.PAYMENT.equals(movement.type())
                    ? total.add(amount) : total.subtract(amount);
        }
        return total.setScale(2, RoundingMode.HALF_UP);
    }

    private Map<MovementKey, Integer> diff(List<Movement> expected, List<Movement> actual) {
        Map<MovementKey, Integer> counts = new HashMap<>();
        for (Movement movement : expected) {
            MovementKey key = new MovementKey(movement.reference(), movement.type(),
                    movement.amountArs() == null ? BigDecimal.ZERO
                            : movement.amountArs().setScale(2, RoundingMode.HALF_UP));
            counts.merge(key, 1, Integer::sum);
        }
        for (Movement movement : actual) {
            MovementKey key = new MovementKey(movement.reference(), movement.type(),
                    movement.amountArs() == null ? BigDecimal.ZERO
                            : movement.amountArs().setScale(2, RoundingMode.HALF_UP));
            counts.computeIfPresent(key, (ignored, count) -> count == 1 ? null : count - 1);
        }
        return counts;
    }

    private LocalDate parseDate(String rawDate) {
        if (rawDate == null || rawDate.isBlank()) {
            return LocalDate.now(MercadoPagoMovementsGateway.ART).minusDays(1);
        }
        try {
            LocalDate date = LocalDate.parse(rawDate.trim());
            if (date.isAfter(LocalDate.now(MercadoPagoMovementsGateway.ART))) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "la fecha no puede ser futura");
            }
            return date;
        } catch (java.time.format.DateTimeParseException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "fecha inválida, use YYYY-MM-DD");
        }
    }

    private void requireInternalKey(String apiKey) {
        if (!InternalApiKeys.matches(apiKey, internalApiKey)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "clave interna inválida");
        }
    }

    private String message(RuntimeException exception) {
        String message = exception.getMessage();
        return message == null ? exception.getClass().getSimpleName() : message;
    }

    private ReconciliationResponse toResponse(ReconciliationReport report) {
        return new ReconciliationResponse(report.getReportDate().toString(),
                report.getStatus().name(), report.getLocalTotalArs(),
                report.getProviderTotalArs(), report.getDifferenceArs(),
                report.getLocalMovements(), report.getProviderMovements(),
                report.getMissingInProvider(), report.getMissingInLocal(),
                report.getAttempts(), report.getLastError(), report.getGeneratedAt());
    }
}
