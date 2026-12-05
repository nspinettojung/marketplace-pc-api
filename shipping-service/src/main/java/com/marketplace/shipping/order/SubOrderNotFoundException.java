package com.marketplace.shipping.order;

public class SubOrderNotFoundException extends RuntimeException {

    public SubOrderNotFoundException(String subOrderId) {
        super("suborden no encontrada: " + subOrderId);
    }
}
