package com.marketplace.compatibility.catalog;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.NOT_FOUND)
public class ComponentNotFoundException extends RuntimeException {

    public ComponentNotFoundException(String componentId) {
        super("componente no encontrado: " + componentId);
    }
}
