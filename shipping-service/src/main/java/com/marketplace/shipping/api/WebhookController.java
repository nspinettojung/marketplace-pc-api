package com.marketplace.shipping.api;

import com.marketplace.shipping.service.ShipmentService;
import com.marketplace.shipping.service.ShipmentView;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/shipping/webhooks")
public class WebhookController {

    private final ShipmentService shipments;

    public WebhookController(ShipmentService shipments) {
        this.shipments = shipments;
    }

    public record TrackingWebhook(String eventId, String trackingNumber, String status,
                                  String description) {
    }

    @PostMapping("/tracking")
    public ShipmentView tracking(
            @RequestHeader(name = "X-Internal-Api-Key", required = false) String apiKey,
            @RequestBody TrackingWebhook request) {
        if (request == null) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST, "el cuerpo es obligatorio");
        }
        return shipments.webhook(apiKey, request.eventId(), request.trackingNumber(),
                request.status(), request.description());
    }
}
