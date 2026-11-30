package com.marketplace.order.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.math.BigDecimal;

@Embeddable
public class OrderItem {

    @Column(name = "offer_id", nullable = false)
    private String offerId;

    @Column(name = "product_id", nullable = false)
    private String productId;

    @Column(nullable = false)
    private String name;

    @Column(name = "unit_price_ars", nullable = false)
    private BigDecimal unitPriceArs;

    @Column(nullable = false)
    private int quantity;

    @Column(nullable = false)
    private BigDecimal subtotal;

    protected OrderItem() {
    }

    public OrderItem(String offerId, String productId, String name, BigDecimal unitPriceArs, int quantity) {
        this.offerId = offerId;
        this.productId = productId;
        this.name = name;
        this.unitPriceArs = unitPriceArs;
        this.quantity = quantity;
        this.subtotal = unitPriceArs.multiply(BigDecimal.valueOf(quantity));
    }

    public String getOfferId() {
        return offerId;
    }

    public String getProductId() {
        return productId;
    }

    public String getName() {
        return name;
    }

    public BigDecimal getUnitPriceArs() {
        return unitPriceArs;
    }

    public int getQuantity() {
        return quantity;
    }

    public BigDecimal getSubtotal() {
        return subtotal;
    }
}
