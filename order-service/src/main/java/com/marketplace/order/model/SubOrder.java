package com.marketplace.order.model;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "sub_orders")
public class SubOrder {

    @Id
    private String id;

    @Column(name = "seller_id", nullable = false)
    private String sellerId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private OrderStatus status;

    @Column(name = "subtotal_ars", nullable = false)
    private BigDecimal subtotalArs;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "sub_order_items", joinColumns = @JoinColumn(name = "sub_order_id"))
    private List<OrderItem> items = new ArrayList<>();

    protected SubOrder() {
    }

    public SubOrder(String id, String sellerId, OrderStatus status, List<OrderItem> items) {
        this.id = id;
        this.sellerId = sellerId;
        this.status = status;
        this.items = new ArrayList<>(items);
        this.subtotalArs = items.stream()
                .map(OrderItem::getSubtotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public String getId() {
        return id;
    }

    public void markPaid() {
        this.status = OrderStatus.PAID;
    }

    public void markPreparing() {
        this.status = OrderStatus.PREPARING;
    }

    public void markShipped() {
        this.status = OrderStatus.SHIPPED;
    }

    public void markDelivered() {
        this.status = OrderStatus.DELIVERED;
    }

    public void cancel() {
        this.status = OrderStatus.CANCELLED;
    }

    public String getSellerId() {
        return sellerId;
    }

    public OrderStatus getStatus() {
        return status;
    }

    public BigDecimal getSubtotalArs() {
        return subtotalArs;
    }

    public List<OrderItem> getItems() {
        return items;
    }
}
