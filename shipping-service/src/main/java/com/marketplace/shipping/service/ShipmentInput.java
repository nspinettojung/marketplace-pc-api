package com.marketplace.shipping.service;

import com.marketplace.shipping.model.Destination;
import com.marketplace.shipping.model.PackageInfo;

public record ShipmentInput(String subOrderId, String recipientName, Destination destination,
                            PackageInfo packageInfo, String carrier, String pickupAddress) {
}
