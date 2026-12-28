package com.marketplace.invoicing.seller;

public interface SellerClient {

    /**
     * Datos fiscales del vendedor para armar el comprobante. Devuelve null si
     * el vendedor no existe.
     */
    SellerSnapshot byId(String sellerId);

    /**
     * Resuelve el vendedor autenticado a partir de su token. Devuelve null si
     * el usuario no es un vendedor registrado.
     */
    SellerSnapshot me(String authorization);

    /**
     * Comisión aplicable a un vendedor y categoría, resuelta por seller-service.
     * Devuelve null si seller-service no tiene el dato.
     */
    CommissionProfile commission(String sellerId, String category);
}
