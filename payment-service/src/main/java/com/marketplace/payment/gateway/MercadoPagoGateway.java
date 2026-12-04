package com.marketplace.payment.gateway;

import java.math.BigDecimal;

public interface MercadoPagoGateway {

    record Preference(String preferenceId, String initPoint) {
    }

    Preference createPreference(String paymentId, BigDecimal amountArs, String description);
}
