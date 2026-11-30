package com.marketplace.order.catalog;

import java.math.BigDecimal;

public record OfferSnapshot(String offerId, String productId, String name, String sellerId,
                            BigDecimal priceArs, int stock, boolean available) {
}
