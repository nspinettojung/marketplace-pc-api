package com.marketplace.builder.compatibility;

public class CompatibilityUnavailableException extends RuntimeException {

    public CompatibilityUnavailableException() {
        super("el servicio de compatibilidad no está disponible");
    }
}
