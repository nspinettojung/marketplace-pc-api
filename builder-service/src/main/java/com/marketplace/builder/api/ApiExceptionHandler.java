package com.marketplace.builder.api;

import com.marketplace.builder.cart.CartConflictException;
import com.marketplace.builder.cart.CartUnavailableException;
import com.marketplace.builder.catalog.CatalogUnavailableException;
import com.marketplace.builder.catalog.ComponentNotFoundException;
import com.marketplace.builder.compatibility.CompatibilityUnavailableException;
import com.marketplace.builder.service.ConversionConflictException;
import com.marketplace.builder.service.InvalidBuildException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;

@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(InvalidBuildException.class)
    ResponseEntity<Map<String, String>> invalidBuild(InvalidBuildException exception) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(Map.of("message", exception.getMessage()));
    }

    @ExceptionHandler(ComponentNotFoundException.class)
    ResponseEntity<Map<String, String>> componentNotFound(ComponentNotFoundException exception) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(Map.of("message", exception.getMessage()));
    }

    @ExceptionHandler(CatalogUnavailableException.class)
    ResponseEntity<Map<String, String>> catalogUnavailable(CatalogUnavailableException exception) {
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                .body(Map.of("message", exception.getMessage()));
    }

    @ExceptionHandler(CompatibilityUnavailableException.class)
    ResponseEntity<Map<String, String>> compatibilityUnavailable(
            CompatibilityUnavailableException exception) {
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                .body(Map.of("message", exception.getMessage()));
    }

    @ExceptionHandler(CartUnavailableException.class)
    ResponseEntity<Map<String, String>> cartUnavailable(CartUnavailableException exception) {
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                .body(Map.of("message", exception.getMessage()));
    }

    @ExceptionHandler(CartConflictException.class)
    ResponseEntity<Map<String, String>> cartConflict(CartConflictException exception) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(Map.of("message", exception.getMessage()));
    }

    @ExceptionHandler(ConversionConflictException.class)
    ResponseEntity<Map<String, String>> conversionConflict(ConversionConflictException exception) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(Map.of("message", exception.getMessage()));
    }
}
