package com.marketplace.security;

import java.util.Set;

/**
 * Reglas mínimas de secretos para el perfil {@code docker}.
 *
 * <p>Los valores de desarrollo viven como defaults en {@code application.properties} para
 * poder levantar el entorno local sin configuración. En contenedores esos defaults no son
 * aceptables: el servicio falla al arrancar hasta que se provea un secreto real.</p>
 */
public final class SecretRules {

    public static final int MIN_LENGTH = 32;

    static final Set<String> DEVELOPMENT_DEFAULTS = Set.of(
            "clave-de-desarrollo-para-firmar-jwt-cambiar-en-produccion-1234567890",
            "clave-interna-para-desarrollo-1234567890",
            "clave-de-webhook-para-desarrollo-1234567890");

    private SecretRules() {
    }

    public static void validate(String environmentVariable, String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(environmentVariable + " es obligatorio con el perfil docker");
        }
        if (value.length() < MIN_LENGTH) {
            throw new IllegalStateException(environmentVariable + " debe tener al menos "
                    + MIN_LENGTH + " caracteres");
        }
        if (DEVELOPMENT_DEFAULTS.contains(value)) {
            throw new IllegalStateException(environmentVariable
                    + " no puede usar el valor de desarrollo; definí un secreto propio");
        }
    }
}
