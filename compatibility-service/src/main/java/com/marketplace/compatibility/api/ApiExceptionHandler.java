package com.marketplace.compatibility.api;

import com.marketplace.compatibility.catalog.CatalogUnavailableException;
import com.marketplace.compatibility.catalog.ComponentNotFoundException;
import com.marketplace.compatibility.service.InvalidBuildException;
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
}
