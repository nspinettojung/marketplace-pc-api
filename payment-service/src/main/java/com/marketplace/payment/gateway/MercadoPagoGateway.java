package com.marketplace.payment.gateway;

import java.math.BigDecimal;

public interface MercadoPagoGateway {

    record Preference(String preferenceId, String initPoint) {
    }

    record RefundResult(String reference) {
    }

    Preference createPreference(String paymentId, BigDecimal amountArs, String description);

    RefundResult createRefund(String refundId, String paymentReference, BigDecimal amountArs,
                              String reason);
}
