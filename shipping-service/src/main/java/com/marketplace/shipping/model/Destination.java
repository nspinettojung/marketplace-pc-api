package com.marketplace.shipping.model;

import jakarta.persistence.Embeddable;

@Embeddable
public record Destination(String postalCode, String street, String city, String province) {
}
