package com.marketplace.inventory.catalog;

import java.util.List;

public interface CatalogStockClient {

    /**
     * Devuelve null si la oferta no existe en el catálogo.
     */
    OfferStock offer(String offerId);

    /**
     * Descuenta el stock de todos los ítems en una sola operación atómica e
     * idempotente por operationId. Lanza {@link CatalogStockConflictException}
     * si alguno ya no alcanza.
     */
    void decreaseAll(String operationId, List<StockLine> items);

    record OfferStock(String offerId, int stock, boolean available) {
    }

    record StockLine(String offerId, int quantity) {
    }
}
