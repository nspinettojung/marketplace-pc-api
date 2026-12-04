package com.marketplace.payment.order;

import java.math.BigDecimal;

public record OrderSnapshot(String id, String buyerEmail, String status, BigDecimal totalArs) {
}
