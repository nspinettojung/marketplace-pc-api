package com.marketplace.order.model;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "orders")
public class Order {

    @Id
    private String id;

    @Column(name = "buyer_email", nullable = false)
    private String buyerEmail;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "total_ars", nullable = false)
    private BigDecimal totalArs;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private OrderStatus status;

    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @JoinColumn(name = "order_id", nullable = false)
    private List<SubOrder> subOrders = new ArrayList<>();

    protected Order() {
    }

    public Order(String id, String buyerEmail, Instant createdAt, OrderStatus status) {
        this.id = id;
        this.buyerEmail = buyerEmail;
        this.createdAt = createdAt;
        this.status = status;
        this.totalArs = BigDecimal.ZERO;
    }

    public void addSubOrder(SubOrder subOrder) {
        subOrders.add(subOrder);
        totalArs = subOrders.stream()
                .map(SubOrder::getSubtotalArs)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public void markPaid() {
        this.status = OrderStatus.PAID;
        subOrders.forEach(SubOrder::markPaid);
    }

    public void cancel() {
        this.status = OrderStatus.CANCELLED;
        subOrders.forEach(SubOrder::cancel);
    }

    /**
     * Recalcula el estado global a partir de las subórdenes. Solo aplica cuando
     * la orden ya está paga o en curso; nunca pisa una cancelación o reembolso.
     */
    public void refreshStatusFromSubOrders() {
        if (status != OrderStatus.PAID && status != OrderStatus.PREPARING
                && status != OrderStatus.SHIPPED && status != OrderStatus.DELIVERED
                && status != OrderStatus.RETURN_REQUESTED
                && status != OrderStatus.REFUND_PENDING && status != OrderStatus.REFUNDED) {
            return;
        }
        boolean allRefunded = subOrders.stream()
                .allMatch(subOrder -> subOrder.getStatus() == OrderStatus.REFUNDED);
        boolean anyReturnRequested = subOrders.stream()
                .anyMatch(subOrder -> subOrder.getStatus() == OrderStatus.RETURN_REQUESTED);
        boolean anyRefundPending = subOrders.stream()
                .anyMatch(subOrder -> subOrder.getStatus() == OrderStatus.REFUND_PENDING);
        if (allRefunded) {
            status = OrderStatus.REFUNDED;
            return;
        }
        if (anyReturnRequested) {
            status = OrderStatus.RETURN_REQUESTED;
            return;
        }
        if (anyRefundPending) {
            status = OrderStatus.REFUND_PENDING;
            return;
        }
        // Las subórdenes reembolsadas no hacen retroceder el estado global de la
        // orden: se excluyen del cálculo mientras quede alguna suborden activa.
        List<SubOrder> active = subOrders.stream()
                .filter(subOrder -> subOrder.getStatus() != OrderStatus.REFUNDED
                        && subOrder.getStatus() != OrderStatus.REFUND_PENDING)
                .toList();
        if (active.isEmpty()) {
            return;
        }
        boolean allDelivered = active.stream()
                .allMatch(subOrder -> subOrder.getStatus() == OrderStatus.DELIVERED);
        boolean allShipped = active.stream()
                .allMatch(subOrder -> subOrder.getStatus() == OrderStatus.SHIPPED
                        || subOrder.getStatus() == OrderStatus.DELIVERED);
        boolean anyInProgress = active.stream()
                .anyMatch(subOrder -> subOrder.getStatus() == OrderStatus.PREPARING
                        || subOrder.getStatus() == OrderStatus.SHIPPED
                        || subOrder.getStatus() == OrderStatus.DELIVERED);
        if (allDelivered) {
            status = OrderStatus.DELIVERED;
        } else if (allShipped) {
            status = OrderStatus.SHIPPED;
        } else if (anyInProgress) {
            status = OrderStatus.PREPARING;
        }
    }

    public String getId() {
        return id;
    }

    public String getBuyerEmail() {
        return buyerEmail;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public BigDecimal getTotalArs() {
        return totalArs;
    }

    public OrderStatus getStatus() {
        return status;
    }

    public List<SubOrder> getSubOrders() {
        return subOrders;
    }
}
