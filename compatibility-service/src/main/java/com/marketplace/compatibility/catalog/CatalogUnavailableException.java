package com.marketplace.compatibility.catalog;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.BAD_GATEWAY)
public class CatalogUnavailableException extends RuntimeException {

    public CatalogUnavailableException() {
        super("no se pudo consultar el catálogo");
    }
}
