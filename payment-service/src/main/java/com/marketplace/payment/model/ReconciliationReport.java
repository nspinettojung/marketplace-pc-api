package com.marketplace.payment.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

@Entity
@Table(name = "reconciliation_reports")
public class ReconciliationReport {

    @Id
    private String id;

    @Column(name = "report_date", nullable = false, unique = true)
    private LocalDate reportDate;

    @Column(name = "local_total_ars", nullable = false, precision = 38, scale = 2)
    private BigDecimal localTotalArs;

    @Column(name = "provider_total_ars", precision = 38, scale = 2)
    private BigDecimal providerTotalArs;

    @Column(name = "difference_ars", precision = 38, scale = 2)
    private BigDecimal differenceArs;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ReconciliationStatus status;

    @Column(name = "local_movements", nullable = false)
    private int localMovements;

    @Column(name = "provider_movements", nullable = false)
    private int providerMovements;

    @Column(name = "missing_in_provider", nullable = false)
    private int missingInProvider;

    @Column(name = "missing_in_local", nullable = false)
    private int missingInLocal;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "last_error", length = 500)
    private String lastError;

    @Column(name = "generated_at", nullable = false)
    private Instant generatedAt;

    protected ReconciliationReport() {
    }

    public ReconciliationReport(String id, LocalDate reportDate, BigDecimal localTotalArs,
                                int localMovements, Instant generatedAt) {
        this.id = id;
        this.reportDate = reportDate;
        this.localTotalArs = localTotalArs;
        this.localMovements = localMovements;
        this.generatedAt = generatedAt.truncatedTo(ChronoUnit.MICROS);
        this.status = ReconciliationStatus.FAILED;
        this.providerMovements = 0;
    }

    public void updateLocal(BigDecimal localTotalArs, int localMovements) {
        this.localTotalArs = localTotalArs;
        this.localMovements = localMovements;
    }

    public void recordSuccess(BigDecimal providerTotalArs, BigDecimal differenceArs,
                              int providerMovements, int missingInProvider, int missingInLocal,
                              Instant generatedAt) {
        this.providerTotalArs = providerTotalArs;
        this.differenceArs = differenceArs;
        this.providerMovements = providerMovements;
        this.missingInProvider = missingInProvider;
        this.missingInLocal = missingInLocal;
        this.status = differenceArs.compareTo(BigDecimal.ZERO) == 0
                && missingInProvider == 0 && missingInLocal == 0
                ? ReconciliationStatus.MATCH
                : ReconciliationStatus.DIFFERENCE;
        this.lastError = null;
        this.generatedAt = generatedAt.truncatedTo(ChronoUnit.MICROS);
        this.attempts++;
    }

    public void recordFailure(String error, Instant generatedAt) {
        this.providerTotalArs = null;
        this.differenceArs = null;
        this.providerMovements = 0;
        this.missingInProvider = 0;
        this.missingInLocal = 0;
        this.status = ReconciliationStatus.FAILED;
        this.lastError = truncate(error);
        this.generatedAt = generatedAt.truncatedTo(ChronoUnit.MICROS);
        this.attempts++;
    }

    private String truncate(String error) {
        if (error == null) {
            return "error desconocido";
        }
        return error.length() > 500 ? error.substring(0, 500) : error;
    }

    public String getId() {
        return id;
    }

    public LocalDate getReportDate() {
        return reportDate;
    }

    public BigDecimal getLocalTotalArs() {
        return localTotalArs;
    }

    public BigDecimal getProviderTotalArs() {
        return providerTotalArs;
    }

    public BigDecimal getDifferenceArs() {
        return differenceArs;
    }

    public ReconciliationStatus getStatus() {
        return status;
    }

    public int getLocalMovements() {
        return localMovements;
    }

    public int getProviderMovements() {
        return providerMovements;
    }

    public int getMissingInProvider() {
        return missingInProvider;
    }

    public int getMissingInLocal() {
        return missingInLocal;
    }

    public int getAttempts() {
        return attempts;
    }

    public String getLastError() {
        return lastError;
    }

    public Instant getGeneratedAt() {
        return generatedAt;
    }
}
