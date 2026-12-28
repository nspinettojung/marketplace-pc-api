package com.marketplace.payment.seller;

import java.math.BigDecimal;

public record SplitProfile(String sellerId, BigDecimal commissionRate, String source,
                           String mpUserId, String connectionStatus) {
}
