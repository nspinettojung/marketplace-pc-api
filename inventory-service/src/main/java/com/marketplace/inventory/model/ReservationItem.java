package com.marketplace.inventory.model;

import jakarta.persistence.Embeddable;

@Embeddable
public record ReservationItem(String offerId, int quantity) {
}
