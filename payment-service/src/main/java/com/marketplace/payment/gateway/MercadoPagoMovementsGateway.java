package com.marketplace.payment.gateway;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

/**
 * Fuente de movimientos del proveedor para la conciliación diaria.
 * La referencia de cada movimiento coincide con el identificador local
 * (external_reference en pagos, metadata.refund_id en reembolsos).
 */
public interface MercadoPagoMovementsGateway {

    String PAYMENT = "PAYMENT";
    String REFUND = "REFUND";
    ZoneId ART = ZoneId.of("America/Argentina/Buenos_Aires");

    record Movement(String reference, String type, BigDecimal amountArs, Instant occurredAt) {
    }

    static Instant startOfDay(LocalDate date) {
        return date.atStartOfDay(ART).toInstant();
    }

    static Instant startOfNextDay(LocalDate date) {
        return date.plusDays(1).atStartOfDay(ART).toInstant();
    }

    List<Movement> movementsFor(LocalDate date);
}
