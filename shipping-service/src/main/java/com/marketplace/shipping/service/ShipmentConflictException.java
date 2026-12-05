package com.marketplace.shipping.service;

public class ShipmentConflictException extends RuntimeException {

    public ShipmentConflictException(String message) {
        super(message);
    }
}
