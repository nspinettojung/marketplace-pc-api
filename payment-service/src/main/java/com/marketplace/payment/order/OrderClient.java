package com.marketplace.payment.order;

public interface OrderClient {

    /**
     * Devuelve la orden del comprador autenticado. Traduce 403/404 del
     * order-service a excepciones equivalentes.
     */
    OrderSnapshot order(String orderId, String authorization);

    /**
     * Marca la orden y sus subórdenes como pagadas. Es idempotente.
     */
    void markPaid(String orderId);

    /**
     * Cancela la orden y sus subórdenes si seguía pendiente de pago. Es idempotente.
     */
    void cancel(String orderId);
}
