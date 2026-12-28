package com.marketplace.payment.order;

import java.math.BigDecimal;
import java.util.List;

public record OrderSnapshot(String id, String buyerEmail, String status, BigDecimal totalArs,
                            List<SubOrder> subOrders) {

    public OrderSnapshot(String id, String buyerEmail, String status, BigDecimal totalArs) {
        this(id, buyerEmail, status, totalArs, List.of());
    }

    public record SubOrder(String id, String sellerId, String category, BigDecimal subtotalArs) {
    }
}
