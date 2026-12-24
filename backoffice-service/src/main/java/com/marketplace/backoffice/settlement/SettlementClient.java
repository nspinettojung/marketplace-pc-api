package com.marketplace.backoffice.settlement;

import java.math.BigDecimal;
import java.time.Instant;

public interface SettlementClient {

    SettlementSnapshot settlement(Instant from, Instant to);

    default BigDecimal eligibleTotal(Instant from, Instant to) {
        SettlementSnapshot snapshot = settlement(from, to);
        return snapshot == null || snapshot.eligibleTotalArs() == null
                ? BigDecimal.ZERO
                : snapshot.eligibleTotalArs();
    }
}
