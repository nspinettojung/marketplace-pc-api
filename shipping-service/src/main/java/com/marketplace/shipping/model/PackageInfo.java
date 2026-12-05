package com.marketplace.shipping.model;

import jakarta.persistence.Embeddable;

@Embeddable
public record PackageInfo(int weightGrams, int lengthCm, int widthCm, int heightCm) {
}
