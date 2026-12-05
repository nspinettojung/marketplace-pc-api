package com.marketplace.order.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;
import java.util.UUID;

/**
 * Registra el resultado de un checkout para que reintentos con la misma
 * Idempotency-Key devuelvan la orden original en lugar de crear otra.
 */
@Entity
@Table(name = "checkout_idempotency",
        uniqueConstraints = @UniqueConstraint(columnNames = {"buyer_email", "idempotency_key"}))
public class CheckoutIdempotency {

    @Id
    private String id;

    @Column(name = "buyer_email", nullable = false)
    private String buyerEmail;

    @Column(name = "idempotency_key", nullable = false)
    private String idempotencyKey;

    @Column(name = "order_id", nullable = false)
    private String orderId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected CheckoutIdempotency() {
    }

    public CheckoutIdempotency(String buyerEmail, String idempotencyKey, String orderId,
                               Instant createdAt) {
        this.id = UUID.randomUUID().toString();
        this.buyerEmail = buyerEmail;
        this.idempotencyKey = idempotencyKey;
        this.orderId = orderId;
        this.createdAt = createdAt;
    }

    public String getOrderId() {
        return orderId;
    }
}
