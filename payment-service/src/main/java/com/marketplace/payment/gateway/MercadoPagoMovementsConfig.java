package com.marketplace.payment.gateway;

import com.marketplace.payment.repository.PaymentRepository;
import com.marketplace.payment.repository.RefundRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class MercadoPagoMovementsConfig {

    @Bean
    MercadoPagoMovementsGateway mercadoPagoMovementsGateway(
            @Value("${mercadopago.access-token:}") String accessToken,
            PaymentRepository payments, RefundRepository refunds) {
        if (accessToken.isBlank()) {
            return new LocalSandboxMovementsGateway(payments, refunds);
        }
        return new HttpMercadoPagoMovementsGateway(accessToken);
    }
}
