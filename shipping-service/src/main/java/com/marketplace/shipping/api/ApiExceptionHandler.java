package com.marketplace.shipping.api;

import com.marketplace.shipping.order.OrderStatusConflictException;
import com.marketplace.shipping.order.OrderUnavailableException;
import com.marketplace.shipping.order.SubOrderNotFoundException;
import com.marketplace.shipping.seller.SellerNotFoundException;
import com.marketplace.shipping.seller.SellerUnavailableException;
import com.marketplace.shipping.service.InvalidShipmentException;
import com.marketplace.shipping.service.ShipmentConflictException;
import com.marketplace.shipping.service.ShipmentNotFoundException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.LinkedHashMap;
import java.util.Map;

@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler({InvalidShipmentException.class, IllegalArgumentException.class})
    public ResponseEntity<Map<String, Object>> badRequest(RuntimeException exception) {
        return body(HttpStatus.BAD_REQUEST, exception.getMessage());
    }

    @ExceptionHandler({ShipmentNotFoundException.class, SubOrderNotFoundException.class})
    public ResponseEntity<Map<String, Object>> notFound(RuntimeException exception) {
        return body(HttpStatus.NOT_FOUND, exception.getMessage());
    }

    @ExceptionHandler(ShipmentConflictException.class)
    public ResponseEntity<Map<String, Object>> conflict(ShipmentConflictException exception) {
        return body(HttpStatus.CONFLICT, exception.getMessage());
    }

    @ExceptionHandler(OrderStatusConflictException.class)
    public ResponseEntity<Map<String, Object>> orderConflict(OrderStatusConflictException exception) {
        return body(HttpStatus.CONFLICT, exception.getMessage());
    }

    @ExceptionHandler(SellerNotFoundException.class)
    public ResponseEntity<Map<String, Object>> sellerNotFound(SellerNotFoundException exception) {
        return body(HttpStatus.FORBIDDEN, exception.getMessage());
    }

    @ExceptionHandler({OrderUnavailableException.class, SellerUnavailableException.class})
    public ResponseEntity<Map<String, Object>> unavailable(RuntimeException exception) {
        return body(HttpStatus.BAD_GATEWAY, exception.getMessage());
    }

    private ResponseEntity<Map<String, Object>> body(HttpStatus status, String message) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("status", status.value());
        payload.put("message", message);
        return ResponseEntity.status(status).body(payload);
    }
}
