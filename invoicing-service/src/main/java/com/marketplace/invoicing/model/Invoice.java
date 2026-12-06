package com.marketplace.invoicing.model;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "invoices",
        uniqueConstraints = @UniqueConstraint(columnNames = {"sub_order_id", "invoice_type"}))
public class Invoice {

    @Id
    private String id;

    @Enumerated(EnumType.STRING)
    @Column(name = "invoice_type", nullable = false)
    private InvoiceType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private InvoiceStatus status;

    @Column(name = "invoice_number", nullable = false, unique = true)
    private String number;

    @Column(name = "point_of_sale", nullable = false)
    private String pointOfSale;

    @Column(nullable = false)
    private String cae;

    @Column(name = "cae_expires_at", nullable = false)
    private Instant caeExpiresAt;

    @Column(name = "issued_at", nullable = false)
    private Instant issuedAt;

    @Column(nullable = false)
    private String currency;

    @Column(name = "total_ars", nullable = false)
    private BigDecimal totalArs;

    @Column(name = "commission_rate", precision = 5, scale = 4)
    private BigDecimal commissionRate;

    @Column(name = "order_id", nullable = false)
    private String orderId;

    @Column(name = "payment_id", nullable = false)
    private String paymentId;

    @Column(name = "sub_order_id", nullable = false)
    private String subOrderId;

    @Column(name = "seller_id", nullable = false)
    private String sellerId;

    @Column(name = "seller_email")
    private String sellerEmail;

    @Column(name = "seller_legal_name")
    private String sellerLegalName;

    @Column(name = "seller_cuit")
    private String sellerCuit;

    @Column(name = "buyer_email", nullable = false)
    private String buyerEmail;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "invoice_lines", joinColumns = @JoinColumn(name = "invoice_id"))
    @OrderColumn(name = "position")
    private List<InvoiceLine> lines = new ArrayList<>();

    protected Invoice() {
    }

    public Invoice(String id, InvoiceType type, String number, String pointOfSale, String cae,
                   Instant caeExpiresAt, Instant issuedAt, BigDecimal totalArs,
                   BigDecimal commissionRate, String orderId, String paymentId, String subOrderId,
                   String sellerId, String sellerEmail, String sellerLegalName, String sellerCuit,
                   String buyerEmail, List<InvoiceLine> lines) {
        this.id = id;
        this.type = type;
        this.status = InvoiceStatus.ISSUED;
        this.number = number;
        this.pointOfSale = pointOfSale;
        this.cae = cae;
        this.caeExpiresAt = caeExpiresAt;
        this.issuedAt = issuedAt;
        this.currency = "ARS";
        this.totalArs = totalArs;
        this.commissionRate = commissionRate;
        this.orderId = orderId;
        this.paymentId = paymentId;
        this.subOrderId = subOrderId;
        this.sellerId = sellerId;
        this.sellerEmail = sellerEmail;
        this.sellerLegalName = sellerLegalName;
        this.sellerCuit = sellerCuit;
        this.buyerEmail = buyerEmail;
        this.lines = new ArrayList<>(lines);
    }

    public String getId() {
        return id;
    }

    public InvoiceType getType() {
        return type;
    }

    public InvoiceStatus getStatus() {
        return status;
    }

    public String getNumber() {
        return number;
    }

    public String getPointOfSale() {
        return pointOfSale;
    }

    public String getCae() {
        return cae;
    }

    public Instant getCaeExpiresAt() {
        return caeExpiresAt;
    }

    public Instant getIssuedAt() {
        return issuedAt;
    }

    public String getCurrency() {
        return currency;
    }

    public BigDecimal getTotalArs() {
        return totalArs;
    }

    public BigDecimal getCommissionRate() {
        return commissionRate;
    }

    public String getOrderId() {
        return orderId;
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

    public String getSellerEmail() {
        return sellerEmail;
    }

    public String getSellerLegalName() {
        return sellerLegalName;
    }

    public String getSellerCuit() {
        return sellerCuit;
    }

    public String getBuyerEmail() {
        return buyerEmail;
    }

    public List<InvoiceLine> getLines() {
        return lines;
    }
}
