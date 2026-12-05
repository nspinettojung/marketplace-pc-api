package com.marketplace.shipping.order;

public record SubOrderSnapshot(String id, String orderId, String buyerEmail, String sellerId,
                               String status) {
}
