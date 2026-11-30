package com.marketplace.cart.catalog;

public interface CatalogClient {

    /**
     * Devuelve la oferta o null si no existe.
     */
    OfferSnapshot offer(String offerId);
}
