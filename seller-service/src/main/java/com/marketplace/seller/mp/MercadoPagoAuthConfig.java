package com.marketplace.seller.mp;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class MercadoPagoAuthConfig {

    @Bean
    MercadoPagoAuthClient mercadoPagoAuthClient(
            @Value("${mercadopago.auth.client-id:}") String clientId,
            @Value("${mercadopago.auth.client-secret:}") String clientSecret,
            @Value("${mercadopago.auth.redirect-uri:http://localhost:8086/api/v1/sellers/me/mercadopago/callback}")
            String redirectUri,
            @Value("${http.connect-timeout:2s}") java.time.Duration connectTimeout,
            @Value("${http.read-timeout:5s}") java.time.Duration readTimeout) {
        if (clientId.isBlank() || clientSecret.isBlank()) {
            return new LocalSandboxMercadoPagoAuthClient(redirectUri);
        }
        return new HttpMercadoPagoAuthClient(clientId, clientSecret, redirectUri,
                connectTimeout, readTimeout);
    }
}
