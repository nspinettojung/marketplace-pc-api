package com.marketplace.builder.catalog;

public class CatalogUnavailableException extends RuntimeException {

    public CatalogUnavailableException() {
        super("el catálogo no está disponible");
    }
}
