package com.marketplace.invoicing.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.math.BigDecimal;
import java.util.Objects;

@Embeddable
public class InvoiceLine {

    @Column(nullable = false)
    private String description;

    @Column(nullable = false)
    private int quantity;

    @Column(name = "unit_price_ars", nullable = false)
    private BigDecimal unitPriceArs;

    @Column(name = "subtotal_ars", nullable = false)
    private BigDecimal subtotalArs;

    protected InvoiceLine() {
    }

    public InvoiceLine(String description, int quantity, BigDecimal unitPriceArs,
                       BigDecimal subtotalArs) {
        this.description = description;
        this.quantity = quantity;
        this.unitPriceArs = unitPriceArs;
        this.subtotalArs = subtotalArs;
    }

    public String getDescription() {
        return description;
    }

    public int getQuantity() {
        return quantity;
    }

    public BigDecimal getUnitPriceArs() {
        return unitPriceArs;
    }

    public BigDecimal getSubtotalArs() {
        return subtotalArs;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof InvoiceLine line)) {
            return false;
        }
        return quantity == line.quantity
                && Objects.equals(description, line.description)
                && Objects.equals(unitPriceArs, line.unitPriceArs)
                && Objects.equals(subtotalArs, line.subtotalArs);
    }

    @Override
    public int hashCode() {
        return Objects.hash(description, quantity, unitPriceArs, subtotalArs);
    }
}
