package com.marketplace.invoicing.order;

public interface OrderClient {

    /**
     * Obtiene la orden completa desde el endpoint interno de order-service.
     * Devuelve null si la orden no existe.
     */
    OrderSnapshot order(String orderId);
}
