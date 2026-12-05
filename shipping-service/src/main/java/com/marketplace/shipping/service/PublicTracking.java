package com.marketplace.shipping.service;

import com.marketplace.shipping.model.TrackingEvent;

import java.util.List;

public record PublicTracking(String trackingNumber, String carrier, String deliveryType,
                             String status, int estimatedDays, List<TrackingEvent> events) {
}
