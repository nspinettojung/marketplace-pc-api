package com.marketplace.security;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.mock.env.MockEnvironment;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DockerSecretsGuardTest {

    private static final String STRONG_JWT =
            "jwt-real-de-produccion-0123456789abcdef0123456789abcdef";

    private MockEnvironment dockerEnvironment() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("docker");
        return environment;
    }

    @Test
    void rejectsDevelopmentDefaultForDeclaredSecret() {
        MockEnvironment environment = dockerEnvironment();
        environment.setProperty("jwt.secret",
                "clave-de-desarrollo-para-firmar-jwt-cambiar-en-produccion-1234567890");

        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> new DockerSecretsGuard(environment).afterPropertiesSet());

        assertTrue(error.getMessage().contains("JWT_SECRET"));
    }

    @Test
    void rejectsShortSecret() {
        MockEnvironment environment = dockerEnvironment();
        environment.setProperty("jwt.secret", "corto");

        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> new DockerSecretsGuard(environment).afterPropertiesSet());

        assertTrue(error.getMessage().contains("al menos 32 caracteres"));
    }

    @Test
    void rejectsBlankSecret() {
        MockEnvironment environment = dockerEnvironment();
        environment.setProperty("internal.api-key", "   ");

        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> new DockerSecretsGuard(environment).afterPropertiesSet());

        assertTrue(error.getMessage().contains("INTERNAL_API_KEY"));
    }

    @Test
    void acceptsStrongDeclaredSecrets() {
        MockEnvironment environment = dockerEnvironment();
        environment.setProperty("jwt.secret", STRONG_JWT);
        environment.setProperty("internal.api-key", "clave-interna-real-0123456789abcdef");
        environment.setProperty("mercadopago.webhook-secret",
                "webhook-real-0123456789abcdef0123456789");

        assertDoesNotThrow(() -> new DockerSecretsGuard(environment).afterPropertiesSet());
    }

    @Test
    void ignoresSecretsTheServiceDoesNotDeclare() {
        MockEnvironment environment = dockerEnvironment();
        environment.setProperty("internal.api-key", "clave-interna-real-0123456789abcdef");
        // jwt.secret y mercadopago.webhook-secret no están declarados por este servicio.

        assertDoesNotThrow(() -> new DockerSecretsGuard(environment).afterPropertiesSet());
    }

    @Test
    void registersAutoConfigurationForServiceClasspath() throws Exception {
        String resource = "META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports";
        try (InputStream in = getClass().getClassLoader().getResourceAsStream(resource)) {
            assertThat(in).isNotNull();
            assertThat(new String(in.readAllBytes(), StandardCharsets.UTF_8))
                    .contains(DockerSecretsAutoConfiguration.class.getName());
        }
    }

    @Test
    void autoConfigurationStopsDockerContextWithDefaultSecret() {
        new ApplicationContextRunner()
                .withUserConfiguration(DockerSecretsAutoConfiguration.class)
                .withInitializer(context -> context.getEnvironment().setActiveProfiles("docker"))
                .withPropertyValues("jwt.secret="
                        + "clave-de-desarrollo-para-firmar-jwt-cambiar-en-produccion-1234567890")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void autoConfigurationStartsDockerContextWithStrongSecret() {
        new ApplicationContextRunner()
                .withUserConfiguration(DockerSecretsAutoConfiguration.class)
                .withInitializer(context -> context.getEnvironment().setActiveProfiles("docker"))
                .withPropertyValues("jwt.secret=" + STRONG_JWT)
                .run(context -> assertThat(context).hasNotFailed());
    }

    @Test
    void ignoresDefaultSecretsOutsideDockerProfile() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("local");
        environment.setProperty("jwt.secret",
                "clave-de-desarrollo-para-firmar-jwt-cambiar-en-produccion-1234567890");

        assertDoesNotThrow(() -> new DockerSecretsGuard(environment).afterPropertiesSet());
    }
}
