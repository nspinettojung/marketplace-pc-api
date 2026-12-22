package com.marketplace.gateway;

import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

/**
 * Registro del limitador por IP después de CORS: un preflight permitido no gasta tokens.
 */
@Configuration
public class GatewayRateLimitConfiguration {

    @Bean
    FilterRegistrationBean<IpRateLimitFilter> ipRateLimitFilterRegistration(GatewaySettings settings) {
        FilterRegistrationBean<IpRateLimitFilter> registration =
                new FilterRegistrationBean<>(new IpRateLimitFilter(settings.requestsPerSecond(), settings.burst()));
        registration.setName("ipRateLimitFilter");
        registration.addUrlPatterns("/*");
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 40);
        return registration;
    }
}
