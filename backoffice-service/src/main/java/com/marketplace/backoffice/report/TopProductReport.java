package com.marketplace.backoffice.report;

import java.math.BigDecimal;

public record TopProductReport(String productId, String name, int quantity,
                               BigDecimal revenueArs) {
}
