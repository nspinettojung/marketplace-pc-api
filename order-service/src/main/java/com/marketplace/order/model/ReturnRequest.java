package com.marketplace.order.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "return_requests")
public class ReturnRequest {

    @Id
    private String id;

    @Column(name = "order_id", nullable = false)
    private String orderId;

    @Column(name = "sub_order_id", nullable = false)
    private String subOrderId;

    @Column(name = "buyer_email", nullable = false)
    private String buyerEmail;

    @Column(nullable = false, length = 500)
    private String reason;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ReturnStatus status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    @Column(name = "resolution_note", length = 500)
    private String resolutionNote;

    @Column(name = "refund_id")
    private String refundId;

    @Column(name = "refund_amount_ars", precision = 19, scale = 2)
    private BigDecimal refundAmountArs;

    @Column(name = "refund_requested_by")
    private String refundRequestedBy;

    @Column(name = "refund_last_error", length = 500)
    private String refundLastError;

    protected ReturnRequest() {
    }

    public ReturnRequest(String id, String orderId, String subOrderId, String buyerEmail,
                         String reason, Instant createdAt) {
        this.id = id;
        this.orderId = orderId;
        this.subOrderId = subOrderId;
        this.buyerEmail = buyerEmail;
        this.reason = reason;
        this.status = ReturnStatus.PENDING;
        this.createdAt = createdAt;
    }

    public void markApproved(Instant resolvedAt, String note) {
        this.status = ReturnStatus.APPROVED;
        this.resolvedAt = resolvedAt;
        this.resolutionNote = note;
    }

    public void markRejected(Instant resolvedAt, String note) {
        this.status = ReturnStatus.REJECTED;
        this.resolvedAt = resolvedAt;
        this.resolutionNote = note;
    }

    public void markRefunded(Instant resolvedAt) {
        this.status = ReturnStatus.REFUNDED;
        this.resolvedAt = resolvedAt;
        this.refundLastError = null;
    }

    public void markRefundPending(Instant approvedAt, String note, BigDecimal amountArs,
                                  String requestedBy) {
        this.status = ReturnStatus.REFUND_PENDING;
        this.resolvedAt = null;
        this.resolutionNote = note;
        this.refundAmountArs = amountArs;
        this.refundRequestedBy = requestedBy;
    }

    public void setRefundId(String refundId) {
        this.refundId = refundId;
    }

    public void setRefundLastError(String error) {
        this.refundLastError = error == null ? null
                : (error.length() > 500 ? error.substring(0, 500) : error);
    }

    public String getId() {
        return id;
    }

    public String getOrderId() {
        return orderId;
    }

    public String getSubOrderId() {
        return subOrderId;
    }

    public String getBuyerEmail() {
        return buyerEmail;
    }

    public String getReason() {
        return reason;
    }

    public ReturnStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getResolvedAt() {
        return resolvedAt;
    }

    public String getResolutionNote() {
        return resolutionNote;
    }

    public String getRefundId() {
        return refundId;
    }

    public BigDecimal getRefundAmountArs() {
        return refundAmountArs;
    }

    public String getRefundRequestedBy() {
        return refundRequestedBy;
    }

    public String getRefundLastError() {
        return refundLastError;
    }
}
