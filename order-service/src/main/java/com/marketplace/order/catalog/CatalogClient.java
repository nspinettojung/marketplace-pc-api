package com.marketplace.order.catalog;

public interface CatalogClient {

    /**
     * Devuelve la oferta o null si no existe.
     */
    OfferSnapshot offer(String offerId);
}
