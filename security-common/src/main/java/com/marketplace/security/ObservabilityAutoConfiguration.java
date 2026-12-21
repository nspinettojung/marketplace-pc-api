package com.marketplace.security;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;
import org.springframework.core.env.Environment;

/**
 * Registra los filtros transversales de observabilidad en cada servicio.
 */
@AutoConfiguration
public class ObservabilityAutoConfiguration {

    @Bean
    FilterRegistrationBean<CorrelationIdFilter> correlationIdFilterRegistration() {
        FilterRegistrationBean<CorrelationIdFilter> registration =
                new FilterRegistrationBean<>(new CorrelationIdFilter());
        registration.setName("correlationIdFilter");
        registration.addUrlPatterns("/*");
        // Antes del filtro de seguridad (orden -100) para correlacionar también los 401.
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 10);
        return registration;
    }

    @Bean
    FilterRegistrationBean<ActuatorInternalApiKeyFilter> actuatorInternalApiKeyFilterRegistration(
            Environment environment) {
        String internalApiKey = environment.getProperty("internal.api-key", "");
        FilterRegistrationBean<ActuatorInternalApiKeyFilter> registration =
                new FilterRegistrationBean<>(new ActuatorInternalApiKeyFilter(internalApiKey));
        registration.setName("actuatorInternalApiKeyFilter");
        registration.addUrlPatterns("/*");
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 20);
        return registration;
    }
}
