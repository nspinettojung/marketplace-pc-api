package com.marketplace.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/** Comparación en tiempo constante de la clave interna compartida entre servicios. */
public final class InternalApiKeys {

    public static final String HEADER = "X-Internal-Api-Key";

    private InternalApiKeys() {
    }

    public static boolean matches(String provided, String expected) {
        if (provided == null || expected == null || expected.isBlank()) {
            return false;
        }
        return MessageDigest.isEqual(provided.getBytes(StandardCharsets.UTF_8),
                expected.getBytes(StandardCharsets.UTF_8));
    }
}
