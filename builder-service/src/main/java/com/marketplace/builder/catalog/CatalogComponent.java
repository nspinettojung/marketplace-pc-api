package com.marketplace.builder.catalog;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

public record CatalogComponent(String id, String name, String category,
                               Map<String, String> specifications,
                               List<OfferDetail> offers) {

    public String specification(String attribute) {
        return specifications == null ? null : specifications.get(attribute);
    }

    public record OfferDetail(String id, String sellerId, BigDecimal priceArs, int stock) {
    }
}
