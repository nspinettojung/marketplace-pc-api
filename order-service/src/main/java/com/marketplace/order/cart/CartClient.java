package com.marketplace.order.cart;

public interface CartClient {

    /**
     * Devuelve el carrito propio del comprador autenticado.
     */
    CartSnapshot ownCart(String authorization);

    /**
     * Vacía el carrito propio después de un checkout exitoso.
     */
    void clear(String authorization);
}
