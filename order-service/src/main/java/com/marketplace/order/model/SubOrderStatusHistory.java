package com.marketplace.order.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "sub_order_status_history")
public class SubOrderStatusHistory {

    @Id
    private String id;

    @Column(name = "sub_order_id", nullable = false)
    private String subOrderId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private OrderStatus status;

    @Column(name = "changed_at", nullable = false)
    private Instant changedAt;

    @Column(length = 500)
    private String note;

    protected SubOrderStatusHistory() {
    }

    public SubOrderStatusHistory(String id, String subOrderId, OrderStatus status, Instant changedAt, String note) {
        this.id = id;
        this.subOrderId = subOrderId;
        this.status = status;
        this.changedAt = changedAt;
        this.note = note;
    }

    public String getId() {
        return id;
    }

    public String getSubOrderId() {
        return subOrderId;
    }

    public OrderStatus getStatus() {
        return status;
    }

    public Instant getChangedAt() {
        return changedAt;
    }

    public String getNote() {
        return note;
    }
}
