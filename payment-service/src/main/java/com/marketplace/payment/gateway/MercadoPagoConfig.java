package com.marketplace.payment.gateway;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class MercadoPagoConfig {

    @Bean
    MercadoPagoGateway mercadoPagoGateway(
            @Value("${mercadopago.access-token:}") String accessToken,
            @Value("${payment.notification-url:http://localhost:8084/api/v1/payments/webhooks/mercadopago}")
            String notificationUrl) {
        if (accessToken.isBlank()) {
            return new LocalSandboxGateway();
        }
        return new HttpMercadoPagoGateway(accessToken, notificationUrl);
    }
}
