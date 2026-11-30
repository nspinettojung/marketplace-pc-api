package com.marketplace.catalog.domain;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OfferAvailabilityTest {

    @Test
    void offerIsAvailableWhenPublishedActiveAndInStock() {
        Offer offer = new Offer("cpu-881", "seller-1", true, true, BigDecimal.TEN, 2);

        assertTrue(offer.isAvailable());
    }

    @Test
    void offerIsUnavailableWhenInactive() {
        Offer offer = new Offer("cpu-881", "seller-1", true, false, BigDecimal.TEN, 2);

        assertFalse(offer.isAvailable());
    }

    @Test
    void offerIsUnavailableWhenStockIsZero() {
        Offer offer = new Offer("cpu-881", "seller-1", true, true, BigDecimal.TEN, 0);

        assertFalse(offer.isAvailable());
    }

    @Test
    void offerIsUnavailableWhenNotPublished() {
        Offer offer = new Offer("cpu-881", "seller-1", false, true, BigDecimal.TEN, 2);

        assertFalse(offer.isAvailable());
    }

    @Test
    void offerIsUnavailableWhenPriceIsMissing() {
        Offer offer = new Offer("cpu-881", "seller-1", true, true, null, 2);

        assertFalse(offer.isAvailable());
    }
}
