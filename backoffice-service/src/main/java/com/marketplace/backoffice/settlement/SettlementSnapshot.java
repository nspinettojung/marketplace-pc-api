package com.marketplace.backoffice.settlement;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record SettlementSnapshot(int holdingDays, List<SubOrderSettlement> items,
                                 BigDecimal eligibleTotalArs) {

    public record SubOrderSettlement(String subOrderId, String orderId, String sellerId,
                                     String status, BigDecimal subtotalArs, Instant deliveredAt,
                                     Instant eligibleAt, boolean eligible,
                                     BigDecimal amountToSettleArs) {
    }
}
