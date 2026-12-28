package com.marketplace.seller.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "sellers")
public class Seller {

    @Id
    private String id;

    @Column(nullable = false, unique = true)
    private String email;

    @Column(nullable = false)
    private String legalName;

    @Column(nullable = false, unique = true)
    private String cuit;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private SellerStatus status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "commission_rate", precision = 5, scale = 4)
    private BigDecimal commissionRate;

    @Column(name = "mp_user_id")
    private String mpUserId;

    protected Seller() {
    }

    public Seller(String id, String email, String legalName, String cuit, Instant createdAt,
                  BigDecimal commissionRate) {
        this.id = id;
        this.email = email;
        this.legalName = legalName;
        this.cuit = cuit;
        this.status = SellerStatus.PENDING;
        this.createdAt = createdAt;
        this.commissionRate = commissionRate;
    }

    public void approve() {
        this.status = SellerStatus.APPROVED;
    }

    public void setCommissionRate(BigDecimal commissionRate) {
        this.commissionRate = commissionRate;
    }

    public void linkMercadoPago(String mpUserId) {
        this.mpUserId = mpUserId;
    }

    public String getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getLegalName() {
        return legalName;
    }

    public String getCuit() {
        return cuit;
    }

    public SellerStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public BigDecimal getCommissionRate() {
        return commissionRate;
    }

    public String getMpUserId() {
        return mpUserId;
    }
}
