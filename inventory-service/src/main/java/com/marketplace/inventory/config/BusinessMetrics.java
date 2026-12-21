package com.marketplace.inventory.config;

import com.marketplace.inventory.model.ReservationStatus;
import com.marketplace.inventory.repository.StockReservationRepository;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Métricas de negocio de inventory-service.
 */
@Configuration
public class BusinessMetrics {

    @Bean
    Gauge activeReservations(
            StockReservationRepository repository, MeterRegistry meterRegistry) {
        return Gauge.builder("marketplace.inventory.reservations.active", repository,
                        source -> source.findByStatus(ReservationStatus.ACTIVE).size())
                .description("Reservas de stock activas")
                .register(meterRegistry);
    }
}
