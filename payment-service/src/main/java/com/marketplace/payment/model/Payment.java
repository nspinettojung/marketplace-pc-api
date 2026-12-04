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
@Table(name = "payments")
public class Payment {

    @Id
    private String id;

    @Column(name = "order_id", nullable = false)
    private String orderId;

    @Column(name = "buyer_email", nullable = false)
    private String buyerEmail;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PaymentMethod method;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PaymentStatus status;

    @Column(name = "amount_ars", nullable = false)
    private BigDecimal amountArs;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "expires_at")
    private Instant expiresAt;

    @Column(name = "provider_reference")
    private String providerReference;

    @Column(name = "init_point")
    private String initPoint;

    @Column(name = "transfer_alias")
    private String transferAlias;

    @Column(name = "transfer_cbu")
    private String transferCbu;

    @Column(name = "transfer_holder")
    private String transferHolder;

    protected Payment() {
    }

    public Payment(String id, String orderId, String buyerEmail, PaymentMethod method,
                   PaymentStatus status, BigDecimal amountArs, Instant createdAt) {
        this.id = id;
        this.orderId = orderId;
        this.buyerEmail = buyerEmail;
        this.method = method;
        this.status = status;
        this.amountArs = amountArs;
        this.createdAt = createdAt;
    }

    public void transferTo(String alias, String cbu, String holder, Instant expiresAt) {
        this.transferAlias = alias;
        this.transferCbu = cbu;
        this.transferHolder = holder;
        this.expiresAt = expiresAt;
    }

    public void preference(String providerReference, String initPoint) {
        this.providerReference = providerReference;
        this.initPoint = initPoint;
    }

    public void approve() {
        this.status = PaymentStatus.APPROVED;
    }

    public void reject() {
        this.status = PaymentStatus.REJECTED;
    }

    public String getId() {
        return id;
    }

    public String getOrderId() {
        return orderId;
    }

    public String getBuyerEmail() {
        return buyerEmail;
    }

    public PaymentMethod getMethod() {
        return method;
    }

    public PaymentStatus getStatus() {
        return status;
    }

    public BigDecimal getAmountArs() {
        return amountArs;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public String getProviderReference() {
        return providerReference;
    }

    public String getInitPoint() {
        return initPoint;
    }

    public String getTransferAlias() {
        return transferAlias;
    }

    public String getTransferCbu() {
        return transferCbu;
    }

    public String getTransferHolder() {
        return transferHolder;
    }
}
