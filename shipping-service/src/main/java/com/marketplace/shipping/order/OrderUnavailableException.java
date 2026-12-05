package com.marketplace.shipping.order;

public class OrderUnavailableException extends RuntimeException {

    public OrderUnavailableException() {
        super("el servicio de órdenes no está disponible");
    }
}
