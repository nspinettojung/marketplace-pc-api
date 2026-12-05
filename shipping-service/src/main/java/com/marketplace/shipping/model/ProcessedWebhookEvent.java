package com.marketplace.shipping.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "processed_webhook_events")
public class ProcessedWebhookEvent {

    @Id
    @Column(name = "event_id")
    private String eventId;

    @Column(name = "shipment_id", nullable = false)
    private String shipmentId;

    @Column(name = "processed_at", nullable = false)
    private Instant processedAt;

    protected ProcessedWebhookEvent() {
    }

    public ProcessedWebhookEvent(String eventId, String shipmentId, Instant processedAt) {
        this.eventId = eventId;
        this.shipmentId = shipmentId;
        this.processedAt = processedAt;
    }

    public String getEventId() {
        return eventId;
    }

    public String getShipmentId() {
        return shipmentId;
    }

    public Instant getProcessedAt() {
        return processedAt;
    }
}
