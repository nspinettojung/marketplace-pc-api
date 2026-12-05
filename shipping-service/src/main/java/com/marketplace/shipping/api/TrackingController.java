package com.marketplace.shipping.api;

import com.marketplace.shipping.service.PublicTracking;
import com.marketplace.shipping.service.ShipmentService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/shipping")
public class TrackingController {

    private final ShipmentService shipments;

    public TrackingController(ShipmentService shipments) {
        this.shipments = shipments;
    }

    @GetMapping("/tracking/{trackingNumber}")
    public PublicTracking tracking(@PathVariable("trackingNumber") String trackingNumber) {
        return shipments.tracking(trackingNumber);
    }
}
