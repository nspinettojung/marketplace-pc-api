package com.marketplace.payment.invoicing;

public interface InvoicingClient {

    /**
     * Pide a invoicing-service que emita los comprobantes de la orden pagada.
     * El endpoint es idempotente, así que un reintento no duplica facturas.
     */
    void issue(String orderId, String paymentId);
}
