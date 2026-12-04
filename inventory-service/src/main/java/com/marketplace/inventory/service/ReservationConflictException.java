package com.marketplace.inventory.service;

import java.util.List;
import java.util.Map;

public class ReservationConflictException extends RuntimeException {

    private final List<Map<String, Object>> issues;

    public ReservationConflictException(List<Map<String, Object>> issues) {
        super("no hay stock suficiente para reservar el pedido");
        this.issues = List.copyOf(issues);
    }

    public List<Map<String, Object>> getIssues() {
        return issues;
    }
}
