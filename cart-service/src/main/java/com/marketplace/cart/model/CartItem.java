package com.marketplace.cart.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.math.BigDecimal;

@Embeddable
public class CartItem {

    @Column(name = "offer_id", nullable = false)
    private String offerId;

    @Column(name = "product_id", nullable = false)
    private String productId;

    @Column(nullable = false)
    private String name;

    @Column(name = "seller_id", nullable = false)
    private String sellerId;

    @Column(name = "unit_price_ars", nullable = false)
    private BigDecimal unitPriceArs;

    @Column(nullable = false)
    private int quantity;

    protected CartItem() {
    }

    public CartItem(String offerId, String productId, String name, String sellerId,
                    BigDecimal unitPriceArs, int quantity) {
        this.offerId = offerId;
        this.productId = productId;
        this.name = name;
        this.sellerId = sellerId;
        this.unitPriceArs = unitPriceArs;
        this.quantity = quantity;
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

    public String getSellerId() {
        return sellerId;
    }

    public BigDecimal getUnitPriceArs() {
        return unitPriceArs;
    }

    public int getQuantity() {
        return quantity;
    }

    public void addQuantity(int extra) {
        this.quantity += extra;
    }

    public void changeQuantity(int value) {
        this.quantity = value;
    }

    public BigDecimal getSubtotal() {
        return unitPriceArs.multiply(BigDecimal.valueOf(quantity));
    }
}
