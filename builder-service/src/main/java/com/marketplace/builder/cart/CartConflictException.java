package com.marketplace.builder.cart;

public class CartConflictException extends RuntimeException {

    public CartConflictException(String message) {
        super(message);
    }
}
