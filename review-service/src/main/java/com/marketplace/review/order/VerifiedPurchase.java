package com.marketplace.review.order;

public record VerifiedPurchase(boolean verified, String orderId, String subOrderId) {
}
