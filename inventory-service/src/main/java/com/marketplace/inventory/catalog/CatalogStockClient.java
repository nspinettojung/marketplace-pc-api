package com.marketplace.inventory.catalog;

public interface CatalogStockClient {

    /**
     * Devuelve null si la oferta no existe en el catálogo.
     */
    OfferStock offer(String offerId);

    /**
     * Descuenta stock físico. Lanza {@link CatalogStockConflictException} si ya no alcanza.
     */
    OfferStock decrease(String offerId, int quantity);

    record OfferStock(String offerId, int stock, boolean available) {
    }
}
