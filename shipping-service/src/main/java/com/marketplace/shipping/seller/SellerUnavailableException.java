package com.marketplace.shipping.seller;

public class SellerUnavailableException extends RuntimeException {

    public SellerUnavailableException() {
        super("el servicio de vendedores no está disponible");
    }
}
