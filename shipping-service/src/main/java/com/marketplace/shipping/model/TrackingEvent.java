package com.marketplace.shipping.model;

import jakarta.persistence.Embeddable;

import java.time.Instant;

@Embeddable
public record TrackingEvent(String status, String description, Instant occurredAt) {
}
