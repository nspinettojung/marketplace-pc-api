package com.marketplace.review.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;

@Entity
@Table(name = "reviews",
        uniqueConstraints = @UniqueConstraint(columnNames = {"buyer_email", "product_id"}))
public class Review {

    @Id
    private String id;

    @Column(name = "product_id", nullable = false)
    private String productId;

    @Column(name = "buyer_email", nullable = false)
    private String buyerEmail;

    @Column(name = "order_id", nullable = false)
    private String orderId;

    @Column(name = "sub_order_id", nullable = false)
    private String subOrderId;

    @Column(nullable = false)
    private int rating;

    @Column(length = 1000)
    private String comment;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected Review() {
    }

    public Review(String id, String productId, String buyerEmail, String orderId,
                  String subOrderId, int rating, String comment, Instant createdAt) {
        this.id = id;
        this.productId = productId;
        this.buyerEmail = buyerEmail;
        this.orderId = orderId;
        this.subOrderId = subOrderId;
        this.rating = rating;
        this.comment = comment;
        this.createdAt = createdAt;
    }

    public String getId() {
        return id;
    }

    public String getProductId() {
        return productId;
    }

    public String getBuyerEmail() {
        return buyerEmail;
    }

    public int getRating() {
        return rating;
    }

    public String getComment() {
        return comment;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
