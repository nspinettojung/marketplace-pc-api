package com.marketplace.builder.catalog;

public class ComponentNotFoundException extends RuntimeException {

    public ComponentNotFoundException(String componentId) {
        super("Componente no encontrado: " + componentId);
    }
}
