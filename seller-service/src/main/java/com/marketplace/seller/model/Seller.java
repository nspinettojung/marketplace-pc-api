package com.marketplace.seller.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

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

    protected Seller() {
    }

    public Seller(String id, String email, String legalName, String cuit, Instant createdAt) {
        this.id = id;
        this.email = email;
        this.legalName = legalName;
        this.cuit = cuit;
        this.status = SellerStatus.PENDING;
        this.createdAt = createdAt;
    }

    public void approve() {
        this.status = SellerStatus.APPROVED;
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
}
