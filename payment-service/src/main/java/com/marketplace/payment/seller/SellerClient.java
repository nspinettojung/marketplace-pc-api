package com.marketplace.payment.seller;

public interface SellerClient {

    /**
     * Comisión y cuenta de Mercado Pago del vendedor para armar el split,
     * resuelta según la categoría del suborden. Devuelve null si el vendedor no existe.
     */
    SplitProfile byId(String sellerId, String category);
}
