package com.marketplace.payment.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "webhook_events")
public class WebhookEvent {

    @Id
    private String id;

    @Column(name = "received_at", nullable = false)
    private Instant receivedAt;

    protected WebhookEvent() {
    }

    public WebhookEvent(String id, Instant receivedAt) {
        this.id = id;
        this.receivedAt = receivedAt;
    }

    public String getId() {
        return id;
    }

    public Instant getReceivedAt() {
        return receivedAt;
    }
}
