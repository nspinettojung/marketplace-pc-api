package com.marketplace.payment.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "refunds")
public class Refund {

    @Id
    private String id;

    @Column(name = "payment_id", nullable = false)
    private String paymentId;

    @Column(name = "order_id", nullable = false)
    private String orderId;

    @Column(name = "return_id", nullable = false)
    private String returnId;

    @Column(name = "idempotency_key", nullable = false, unique = true)
    private String idempotencyKey;

    @Column(name = "requested_by", nullable = false)
    private String requestedBy;

    @Column(nullable = false, length = 500)
    private String reason;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private RefundStatus status;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PaymentMethod method;

    @Column(name = "amount_ars", nullable = false)
    private BigDecimal amountArs;

    @Column(name = "provider_reference")
    private String providerReference;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    @Column(name = "last_error", length = 500)
    private String lastError;

    protected Refund() {
    }

    public Refund(String id, String paymentId, String orderId, String returnId,
                  String idempotencyKey, String requestedBy, String reason,
                  PaymentMethod method, BigDecimal amountArs, Instant createdAt) {
        this.id = id;
        this.paymentId = paymentId;
        this.orderId = orderId;
        this.returnId = returnId;
        this.idempotencyKey = idempotencyKey;
        this.requestedBy = requestedBy;
        this.reason = reason;
        this.method = method;
        this.amountArs = amountArs;
        this.createdAt = createdAt;
        this.status = method == PaymentMethod.TRANSFER ? RefundStatus.REFUNDED : RefundStatus.PENDING;
        if (method == PaymentMethod.TRANSFER) {
            this.resolvedAt = createdAt;
        }
    }

    public void markRefunded(String providerReference, Instant resolvedAt) {
        this.status = RefundStatus.REFUNDED;
        this.providerReference = providerReference;
        this.resolvedAt = resolvedAt;
        this.lastError = null;
    }

    public void markFailed(String error) {
        this.status = RefundStatus.FAILED;
        this.lastError = truncate(error);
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

    public String getPaymentId() {
        return paymentId;
    }

    public String getOrderId() {
        return orderId;
    }

    public String getReturnId() {
        return returnId;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public String getRequestedBy() {
        return requestedBy;
    }

    public String getReason() {
        return reason;
    }

    public RefundStatus getStatus() {
        return status;
    }

    public PaymentMethod getMethod() {
        return method;
    }

    public BigDecimal getAmountArs() {
        return amountArs;
    }

    public String getProviderReference() {
        return providerReference;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getResolvedAt() {
        return resolvedAt;
    }

    public String getLastError() {
        return lastError;
    }
}
