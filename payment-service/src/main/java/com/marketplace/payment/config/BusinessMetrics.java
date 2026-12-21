package com.marketplace.payment.config;

import com.marketplace.payment.repository.PendingInvoiceIssuanceRepository;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Métricas de negocio de payment-service.
 */
@Configuration
public class BusinessMetrics {

    @Bean
    Gauge pendingInvoiceIssuances(
            PendingInvoiceIssuanceRepository repository, MeterRegistry meterRegistry) {
        return Gauge.builder("marketplace.invoices.pending", repository,
                        PendingInvoiceIssuanceRepository::count)
                .description("Facturas pendientes de emisión")
                .register(meterRegistry);
    }
}
