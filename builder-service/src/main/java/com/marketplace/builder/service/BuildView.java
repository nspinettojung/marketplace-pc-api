package com.marketplace.builder.service;

import com.marketplace.builder.compatibility.Issue;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record BuildView(String id, String name, String visibility, String shareToken,
                        Components components, Validation validation,
                        int estimatedPowerW, int recommendedPsuW,
                        Pricing pricing, Instant createdAt, Instant updatedAt) {

    public record Components(String cpuId, String motherboardId, String gpuId, String psuId,
                             List<Ram> rams) {
    }

    public record Ram(String productId, int quantity) {
    }

    public record Validation(String rulesVersion, boolean valid, List<Issue> issues) {
    }

    public record Pricing(List<PricedComponent> offers, BigDecimal totalArs,
                          boolean complete, List<String> missingProductIds) {
    }

    public record PricedComponent(String productId, String name, String category, String role,
                                  String offerId, String sellerId, BigDecimal unitPriceArs,
                                  int quantity, BigDecimal subtotalArs) {
    }
}
