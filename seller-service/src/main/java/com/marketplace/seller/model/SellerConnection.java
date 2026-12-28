package com.marketplace.seller.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "seller_mp_connections")
public class SellerConnection {

    @Id
    @Column(name = "seller_id")
    private String sellerId;

    @Column(name = "mp_user_id")
    private String mpUserId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private SellerConnectionStatus status;

    @Column(name = "state", nullable = false)
    private String state;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected SellerConnection() {
    }

    public SellerConnection(String sellerId, String state, Instant now) {
        this.sellerId = sellerId;
        this.status = SellerConnectionStatus.PENDING;
        this.state = state;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void link(String mpUserId, Instant now) {
        this.mpUserId = mpUserId;
        this.status = SellerConnectionStatus.LINKED;
        this.updatedAt = now;
    }

    public String getSellerId() {
        return sellerId;
    }

    public String getMpUserId() {
        return mpUserId;
    }

    public SellerConnectionStatus getStatus() {
        return status;
    }

    public String getState() {
        return state;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
