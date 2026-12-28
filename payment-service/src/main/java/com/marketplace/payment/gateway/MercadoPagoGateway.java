package com.marketplace.payment.gateway;

import java.math.BigDecimal;
import java.util.List;

public interface MercadoPagoGateway {

    record SplitLine(String subOrderId, String sellerId, String mpUserId, BigDecimal grossArs,
                     BigDecimal commissionArs, BigDecimal sellerAmountArs) {
    }

    record Preference(String preferenceId, String initPoint) {
    }

    record RefundResult(String reference) {
    }

    Preference createPreference(String paymentId, BigDecimal amountArs, String description,
                                List<SplitLine> splitLines);

    RefundResult createRefund(String refundId, String paymentReference, BigDecimal amountArs,
                              String reason);
}
