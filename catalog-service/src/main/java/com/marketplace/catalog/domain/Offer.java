package com.marketplace.catalog.domain;

import jakarta.persistence.Embeddable;

import java.math.BigDecimal;

@Embeddable
public record Offer(
        String id,
        String sellerId,
        boolean published,
        boolean active,
        BigDecimal priceArs,
        int stock) {

    public boolean isAvailable() {
        return published && active && priceArs != null && stock > 0;
    }
}
