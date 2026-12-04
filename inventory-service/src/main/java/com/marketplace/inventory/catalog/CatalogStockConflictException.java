package com.marketplace.inventory.catalog;

public class CatalogStockConflictException extends RuntimeException {

    public CatalogStockConflictException() {
        super("el catálogo informó stock insuficiente");
    }
}
