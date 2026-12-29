package com.marketplace.catalog.service;

import java.math.BigDecimal;
import java.util.Map;

/**
 * Parámetros del listado/búsqueda del catálogo, agrupados para pasarlos
 * a la especificación SQL.
 */
public record CatalogQuery(int page, int size, String q, String category,
                           BigDecimal minPrice, BigDecimal maxPrice,
                           Map<String, String> specFilters, SortOption sort) {

    public enum SortOption {
        PRICE_ASC, PRICE_DESC, NEWEST, RELEVANCE;

        public static SortOption from(String value) {
            if (value == null || value.isBlank()) {
                return PRICE_ASC;
            }
            return switch (value.toUpperCase(java.util.Locale.ROOT)) {
                case "PRICE_ASC" -> PRICE_ASC;
                case "PRICE_DESC" -> PRICE_DESC;
                case "NEWEST" -> NEWEST;
                case "RELEVANCE" -> RELEVANCE;
                default -> throw new IllegalArgumentException("sort inválido: " + value);
            };
        }
    }

    public boolean hasQuery() {
        return q != null && !q.isBlank();
    }
}
