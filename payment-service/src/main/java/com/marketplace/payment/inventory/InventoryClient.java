package com.marketplace.payment.inventory;

public interface InventoryClient {

    /**
     * Confirma la reserva y descuenta el stock físico. Idempotente.
     */
    void confirm(String orderId);

    /**
     * Libera la reserva si el pago fue rechazado. Idempotente.
     */
    void release(String orderId);
}
