package com.marketplace.shipping.api;

import com.marketplace.shipping.model.Shipment;
import com.marketplace.shipping.service.LabelService;
import com.marketplace.shipping.service.ShipmentInput;
import com.marketplace.shipping.service.ShipmentService;
import com.marketplace.shipping.service.ShipmentView;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/shipping/shipments")
public class ShipmentController {

    private final ShipmentService shipments;
    private final LabelService labels;

    public ShipmentController(ShipmentService shipments, LabelService labels) {
        this.shipments = shipments;
        this.labels = labels;
    }

    public record StatusRequest(String status, String description) {
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ShipmentView create(Authentication authentication,
                               @RequestHeader("Authorization") String authorization,
                               @RequestBody ShipmentInput input) {
        return shipments.create(authorization, authentication.getName(), input);
    }

    @GetMapping("/{id}")
    public ShipmentView detail(Authentication authentication, @PathVariable("id") String id) {
        return shipments.get(authentication.getName(), id);
    }

    @GetMapping("/by-sub-order/{subOrderId}")
    public ShipmentView bySubOrder(Authentication authentication,
                                   @PathVariable("subOrderId") String subOrderId) {
        return shipments.bySubOrder(authentication.getName(), subOrderId);
    }

    @GetMapping("/{id}/label")
    public ResponseEntity<byte[]> label(Authentication authentication,
                                        @PathVariable("id") String id) {
        Shipment shipment = shipments.requireRead(authentication.getName(), id);
        byte[] pdf = labels.pdf(shipment);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setContentDisposition(ContentDisposition.attachment()
                .filename("etiqueta-" + shipment.getTrackingNumber() + ".pdf")
                .build());
        return new ResponseEntity<>(pdf, headers, HttpStatus.OK);
    }

    @PatchMapping("/{id}/status")
    public ShipmentView updateStatus(Authentication authentication, @PathVariable("id") String id,
                                     @RequestBody StatusRequest request) {
        if (request == null) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST, "el cuerpo es obligatorio");
        }
        return shipments.updateStatus(authentication.getName(), id, request.status(),
                request.description());
    }
}
