package com.marketplace.order.cart;

import java.math.BigDecimal;

public record CartItemSnapshot(String offerId, String productId, String name, String sellerId,
                               BigDecimal unitPriceArs, int quantity) {
}
