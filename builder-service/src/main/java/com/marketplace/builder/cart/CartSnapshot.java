package com.marketplace.builder.cart;

import java.math.BigDecimal;
import java.util.List;

public record CartSnapshot(String id, List<Item> items, BigDecimal total) {

    public record Item(String offerId, String productId, String name, String sellerId,
                       BigDecimal unitPriceArs, int quantity, BigDecimal subtotal) {
    }
}
