package com.marketplace.backoffice.invoice;

import java.math.BigDecimal;
import java.time.Instant;

public record InvoiceSnapshot(String id, String type, String status, String number,
                              Instant issuedAt, String currency, BigDecimal totalArs,
                              String orderId, String subOrderId, String sellerId,
                              String sellerEmail, String sellerLegalName, String buyerEmail) {
}
