package com.marketplace.order.cart;

public interface CartClient {

    /**
     * Devuelve el carrito propio del comprador autenticado.
     */
    CartSnapshot ownCart(String authorization);
}
