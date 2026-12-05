package com.marketplace.shipping.seller;

public class SellerNotFoundException extends RuntimeException {

    public SellerNotFoundException() {
        super("el usuario no es un vendedor registrado");
    }
}
