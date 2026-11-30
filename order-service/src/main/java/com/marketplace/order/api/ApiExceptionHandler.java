package com.marketplace.order.api;

import com.marketplace.order.service.CheckoutConflictException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.LinkedHashMap;
import java.util.Map;

@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(CheckoutConflictException.class)
    public ResponseEntity<Map<String, Object>> checkoutConflict(CheckoutConflictException exception) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", HttpStatus.CONFLICT.value());
        body.put("message", exception.getMessage());
        body.put("issues", exception.getIssues());
        return ResponseEntity.status(HttpStatus.CONFLICT).body(body);
    }
}
