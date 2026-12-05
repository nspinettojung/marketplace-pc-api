package com.marketplace.builder.model;

import jakarta.persistence.Embeddable;

@Embeddable
public record BuildRam(String productId, int quantity) {
}
