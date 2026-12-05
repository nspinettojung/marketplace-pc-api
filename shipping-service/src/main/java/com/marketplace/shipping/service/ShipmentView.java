package com.marketplace.shipping.service;

import com.marketplace.shipping.model.Destination;
import com.marketplace.shipping.model.PackageInfo;
import com.marketplace.shipping.model.TrackingEvent;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record ShipmentView(String id, String subOrderId, String orderId, String sellerId,
                           String sellerEmail, String sellerName, String buyerEmail,
                           String trackingNumber, String carrier, String deliveryType,
                           String status, BigDecimal priceArs, int estimatedDays,
                           String recipientName, Destination destination, PackageInfo packageInfo,
                           String pickupAddress, List<TrackingEvent> events, Instant createdAt,
                           Instant updatedAt) {
}
