package com.marketplace.backoffice.report;

import java.math.BigDecimal;

public record SummaryReport(BigDecimal gmvArs, long ordersTotal, long ordersPaid,
                            long ordersCancelled, long ordersPendingPayment,
                            BigDecimal conversionRate, BigDecimal commissionArs,
                            BigDecimal averageOrderValueArs, BigDecimal amountToSettleArs) {
}
