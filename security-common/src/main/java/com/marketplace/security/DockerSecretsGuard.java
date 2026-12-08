package com.marketplace.security;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.core.env.Environment;

import java.util.Arrays;
import java.util.List;

/**
 * Valida al arrancar que los secretos usados con el perfil {@code docker} sean propios.
 *
 * <p>Solo mira las propiedades que el servicio declara; cada módulo valida los secretos que
 * realmente usa. Se registra como auto-configuración desde {@code security-common}.</p>
 */
public class DockerSecretsGuard implements InitializingBean {

    private static final String DOCKER_PROFILE = "docker";

    private static final List<Secret> SECRETS = List.of(
            new Secret("jwt.secret", "JWT_SECRET"),
            new Secret("internal.api-key", "INTERNAL_API_KEY"),
            new Secret("mercadopago.webhook-secret", "MERCADOPAGO_WEBHOOK_SECRET"));

    private final Environment environment;

    public DockerSecretsGuard(Environment environment) {
        this.environment = environment;
    }

    @Override
    public void afterPropertiesSet() {
        if (!isDockerProfile()) {
            return;
        }
        for (Secret secret : SECRETS) {
            if (environment.containsProperty(secret.property())) {
                SecretRules.validate(secret.environmentVariable(), environment.getProperty(secret.property()));
            }
        }
    }

    private boolean isDockerProfile() {
        return Arrays.asList(environment.getActiveProfiles()).contains(DOCKER_PROFILE);
    }

    private record Secret(String property, String environmentVariable) {
    }
}
