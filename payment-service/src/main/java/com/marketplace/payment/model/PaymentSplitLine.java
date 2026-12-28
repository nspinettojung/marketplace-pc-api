package com.marketplace.payment.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;

@Entity
@Table(name = "payment_split_lines")
public class PaymentSplitLine {

    @Id
    private String id;

    @Column(name = "payment_id", nullable = false)
    private String paymentId;

    @Column(name = "sub_order_id", nullable = false)
    private String subOrderId;

    @Column(name = "seller_id", nullable = false)
    private String sellerId;

    @Column(nullable = false)
    private String category;

    @Column(name = "commission_source", nullable = false)
    private String commissionSource;

    @Column(name = "subtotal_ars", nullable = false, precision = 18, scale = 2)
    private BigDecimal subtotalArs;

    @Column(name = "commission_rate", nullable = false, precision = 5, scale = 4)
    private BigDecimal commissionRate;

    @Column(name = "commission_ars", nullable = false, precision = 18, scale = 2)
    private BigDecimal commissionArs;

    @Column(name = "seller_amount_ars", nullable = false, precision = 18, scale = 2)
    private BigDecimal sellerAmountArs;

    @Column(name = "mp_user_id")
    private String mpUserId;

    @Column(name = "split_applied", nullable = false)
    private boolean splitApplied;

    @Column(nullable = false)
    private String reason;

    protected PaymentSplitLine() {
    }

    public PaymentSplitLine(String id, String paymentId, String subOrderId, String sellerId,
                            String category, String commissionSource, BigDecimal subtotalArs,
                            BigDecimal commissionRate, BigDecimal commissionArs,
                            BigDecimal sellerAmountArs, String mpUserId, boolean splitApplied,
                            String reason) {
        this.id = id;
        this.paymentId = paymentId;
        this.subOrderId = subOrderId;
        this.sellerId = sellerId;
        this.category = category;
        this.commissionSource = commissionSource;
        this.subtotalArs = subtotalArs;
        this.commissionRate = commissionRate;
        this.commissionArs = commissionArs;
        this.sellerAmountArs = sellerAmountArs;
        this.mpUserId = mpUserId;
        this.splitApplied = splitApplied;
        this.reason = reason;
    }

    public String getId() {
        return id;
    }

    public String getPaymentId() {
        return paymentId;
    }

    public String getSubOrderId() {
        return subOrderId;
    }

    public String getSellerId() {
        return sellerId;
    }

    public String getCategory() {
        return category;
    }

    public String getCommissionSource() {
        return commissionSource;
    }

    public BigDecimal getSubtotalArs() {
        return subtotalArs;
    }

    public BigDecimal getCommissionRate() {
        return commissionRate;
    }

    public BigDecimal getCommissionArs() {
        return commissionArs;
    }

    public BigDecimal getSellerAmountArs() {
        return sellerAmountArs;
    }

    public String getMpUserId() {
        return mpUserId;
    }

    public boolean isSplitApplied() {
        return splitApplied;
    }

    public String getReason() {
        return reason;
    }
}
