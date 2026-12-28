package com.marketplace.invoicing.order;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record OrderSnapshot(String id, String buyerEmail, Instant createdAt, BigDecimal totalArs,
                            String status, List<SubOrderSnapshot> subOrders) {

    public record SubOrderSnapshot(String id, String sellerId, String status, BigDecimal subtotalArs,
                                   List<ItemSnapshot> items, String category) {
    }

    public record ItemSnapshot(String offerId, String productId, String name,
                               BigDecimal unitPriceArs, int quantity, BigDecimal subtotal) {
    }
}
