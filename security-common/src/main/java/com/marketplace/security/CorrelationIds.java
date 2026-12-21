package com.marketplace.security;

import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Nombres compartidos para propagar el correlation ID entre servicios.
 *
 * <p>Solo se aceptan valores cortos y de caracteres seguros: el ID termina en logs y
 * cabeceras HTTP, así que no puede incluir saltos de línea ni caracteres de control.</p>
 */
public final class CorrelationIds {

    public static final String HEADER = "X-Correlation-Id";
    public static final String MDC_KEY = "correlationId";
    public static final String REQUEST_ATTRIBUTE = CorrelationIds.class.getName() + ".ID";

    private static final Pattern VALID = Pattern.compile("[A-Za-z0-9._:-]{1,64}");

    private CorrelationIds() {
    }

    /**
     * Devuelve el ID recibido cuando es válido; si no, genera uno nuevo.
     */
    public static String resolve(String header) {
        if (header != null) {
            String candidate = header.trim();
            if (VALID.matcher(candidate).matches()) {
                return candidate;
            }
        }
        return UUID.randomUUID().toString();
    }
}
