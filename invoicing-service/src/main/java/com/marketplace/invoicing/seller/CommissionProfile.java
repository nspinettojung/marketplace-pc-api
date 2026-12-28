package com.marketplace.invoicing.seller;

import java.math.BigDecimal;

/**
 * Comisión resuelta por seller-service (vendedor &gt; categoría &gt; global).
 */
public record CommissionProfile(BigDecimal commissionRate, String source) {
}
