package com.marketplace.inventory.api;

import com.marketplace.inventory.model.ReservationItem;
import com.marketplace.inventory.model.StockReservation;
import com.marketplace.inventory.service.ReservationService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/api/v1/inventory")
public class ReservationController {

    private final ReservationService reservations;

    public ReservationController(ReservationService reservations) {
        this.reservations = reservations;
    }

    public record ItemRequest(String offerId, int quantity) {
    }

    public record ReserveRequest(String orderId, List<ItemRequest> items) {
    }

    public record ItemResponse(String offerId, int quantity) {
    }

    public record ReservationResponse(String orderId, String status, Instant expiresAt,
                                       List<ItemResponse> items) {
    }

    @PostMapping("/reservations")
    public ResponseEntity<ReservationResponse> reserve(
            @RequestHeader(name = "X-Internal-Api-Key", required = false) String apiKey,
            @RequestBody ReserveRequest request) {
        ReservationService.ReservationOutcome outcome = reservations.reserve(apiKey,
                new ReservationService.ReserveRequest(request.orderId(),
                        request.items() == null ? null : request.items().stream()
                                .map(item -> new ReservationItem(item.offerId(), item.quantity()))
                                .toList()));
        return ResponseEntity.status(outcome.created() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(toResponse(outcome.reservation()));
    }

    @GetMapping("/reservations/{orderId}")
    public ReservationResponse get(
            @RequestHeader(name = "X-Internal-Api-Key", required = false) String apiKey,
            @PathVariable("orderId") String orderId) {
        return toResponse(reservations.get(apiKey, orderId));
    }

    @PostMapping("/reservations/{orderId}/confirm")
    public ReservationResponse confirm(
            @RequestHeader(name = "X-Internal-Api-Key", required = false) String apiKey,
            @PathVariable("orderId") String orderId) {
        return toResponse(reservations.confirm(apiKey, orderId));
    }

    @PostMapping("/reservations/{orderId}/release")
    public ReservationResponse release(
            @RequestHeader(name = "X-Internal-Api-Key", required = false) String apiKey,
            @PathVariable("orderId") String orderId) {
        return toResponse(reservations.release(apiKey, orderId));
    }

    private ReservationResponse toResponse(StockReservation reservation) {
        return new ReservationResponse(reservation.getOrderId(), reservation.getStatus().name(),
                reservation.getExpiresAt(),
                reservation.getItems().stream()
                        .map(item -> new ItemResponse(item.offerId(), item.quantity()))
                        .toList());
    }
}
