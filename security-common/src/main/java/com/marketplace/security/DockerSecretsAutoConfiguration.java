package com.marketplace.security;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;

/**
 * Registra {@link DockerSecretsGuard} en cada servicio que dependa de {@code security-common}.
 */
@AutoConfiguration
public class DockerSecretsAutoConfiguration {

    @Bean
    DockerSecretsGuard dockerSecretsGuard(Environment environment) {
        return new DockerSecretsGuard(environment);
    }
}
