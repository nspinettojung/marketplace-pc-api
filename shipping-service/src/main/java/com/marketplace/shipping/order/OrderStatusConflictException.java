package com.marketplace.shipping.order;

public class OrderStatusConflictException extends RuntimeException {

    public OrderStatusConflictException(String message) {
        super(message);
    }
}
