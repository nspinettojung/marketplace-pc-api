package com.marketplace.shipping.service;

public class ShipmentNotFoundException extends RuntimeException {

    public ShipmentNotFoundException(String id) {
        super("envío no encontrado: " + id);
    }
}
