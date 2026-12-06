package com.marketplace.backoffice.report;

import java.math.BigDecimal;

public record TopSellerReport(String sellerId, String legalName, int orders,
                              BigDecimal revenueArs, BigDecimal commissionArs) {
}
