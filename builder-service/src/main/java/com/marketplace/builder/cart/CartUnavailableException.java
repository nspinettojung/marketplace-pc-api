package com.marketplace.builder.cart;

public class CartUnavailableException extends RuntimeException {

    public CartUnavailableException() {
        super("el carrito no está disponible");
    }
}
