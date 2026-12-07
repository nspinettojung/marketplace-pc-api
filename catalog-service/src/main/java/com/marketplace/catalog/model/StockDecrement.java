package com.marketplace.catalog.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Registro de un descuento de stock ya aplicado. La clave combina la operación
 * (orderId) y la oferta para que reintentar la misma confirmación no descuente
 * dos veces.
 */
@Entity
@Table(name = "stock_decrements")
public class StockDecrement {

    @Id
    private String id;

    @Column(name = "operation_id", nullable = false)
    private String operationId;

    @Column(name = "offer_id", nullable = false)
    private String offerId;

    @Column(nullable = false)
    private int quantity;

    @Column(name = "applied_at", nullable = false)
    private Instant appliedAt;

    protected StockDecrement() {
    }

    public StockDecrement(String id, String operationId, String offerId, int quantity,
                          Instant appliedAt) {
        this.id = id;
        this.operationId = operationId;
        this.offerId = offerId;
        this.quantity = quantity;
        this.appliedAt = appliedAt;
    }

    public String getId() {
        return id;
    }

    public String getOperationId() {
        return operationId;
    }

    public String getOfferId() {
        return offerId;
    }

    public int getQuantity() {
        return quantity;
    }

    public Instant getAppliedAt() {
        return appliedAt;
    }
}
