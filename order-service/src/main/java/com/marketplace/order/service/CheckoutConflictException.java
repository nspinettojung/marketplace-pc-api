package com.marketplace.order.service;

import java.util.List;
import java.util.Map;

/**
 * El carrito ya no coincide con el catálogo (precio, stock o disponibilidad).
 * Se lanza antes de persistir la orden.
 */
public class CheckoutConflictException extends RuntimeException {

    private final List<Map<String, Object>> issues;

    public CheckoutConflictException(List<Map<String, Object>> issues) {
        super("el carrito cambió, revisá precios y stock");
        this.issues = List.copyOf(issues);
    }

    public List<Map<String, Object>> getIssues() {
        return issues;
    }
}
