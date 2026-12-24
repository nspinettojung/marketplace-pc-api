package com.marketplace.order.payment;

import java.math.BigDecimal;

/**
 * Cliente interno hacia payment-service para resolver el pago de una orden y
 * gestionar reembolsos idempotentes.
 */
public interface PaymentClient {

    PaymentSnapshot byOrder(String orderId);

    RefundSnapshot createRefund(CreateRefundRequest request);

    RefundSnapshot refund(String refundId);

    RefundSnapshot retryRefund(String refundId);

    record PaymentSnapshot(String id, String orderId, String status, BigDecimal amountArs,
                           String method) {
    }

    record CreateRefundRequest(String paymentId, String returnId, String idempotencyKey,
                               String requestedBy, BigDecimal amountArs, String reason) {
    }

    record RefundSnapshot(String id, String paymentId, String returnId, String status,
                          BigDecimal amountArs, String providerReference, String lastError) {
    }
}
