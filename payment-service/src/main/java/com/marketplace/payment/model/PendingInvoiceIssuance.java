package com.marketplace.payment.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "pending_invoice_issuances")
public class PendingInvoiceIssuance {

    @Id
    @Column(name = "order_id")
    private String orderId;

    @Column(name = "payment_id", nullable = false)
    private String paymentId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "last_attempt_at")
    private Instant lastAttemptAt;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "last_error", length = 500)
    private String lastError;

    protected PendingInvoiceIssuance() {
    }

    public PendingInvoiceIssuance(String orderId, String paymentId, Instant createdAt, String lastError) {
        this.orderId = orderId;
        this.paymentId = paymentId;
        this.createdAt = createdAt;
        this.lastAttemptAt = createdAt;
        this.attempts = 1;
        this.lastError = trim(lastError);
    }

    public void registerFailure(Instant attemptedAt, String error) {
        this.lastAttemptAt = attemptedAt;
        this.attempts++;
        this.lastError = trim(error);
    }

    private String trim(String error) {
        if (error == null) {
            return null;
        }
        return error.length() > 500 ? error.substring(0, 500) : error;
    }

    public String getOrderId() {
        return orderId;
    }

    public String getPaymentId() {
        return paymentId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getLastAttemptAt() {
        return lastAttemptAt;
    }

    public int getAttempts() {
        return attempts;
    }

    public String getLastError() {
        return lastError;
    }
}
