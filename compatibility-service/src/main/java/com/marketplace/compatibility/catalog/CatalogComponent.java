package com.marketplace.compatibility.catalog;

import java.util.Map;

public record CatalogComponent(String id, String name, String category,
                               Map<String, String> specifications) {

    public String specification(String attribute) {
        return specifications == null ? null : specifications.get(attribute);
    }
}
