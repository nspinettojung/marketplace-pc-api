package com.marketplace.seller.service;

import com.marketplace.seller.model.Seller;
import com.marketplace.seller.repository.SellerRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;

/**
 * Fuente única de la comisión del marketplace: vendedor &gt; categoría &gt; default global.
 */
@Service
public class CommissionService {

    private final SellerRepository sellers;
    private final BigDecimal defaultRate;
    private final Map<String, BigDecimal> categoryRates;

    public CommissionService(SellerRepository sellers, CommissionProperties properties) {
        BigDecimal configuredDefault = properties.getDefaultRate();
        validateRate(configuredDefault, "seller.commission-rate.default-rate");
        Map<String, BigDecimal> configuredCategories = properties.getCategory() == null
                ? Map.of() : properties.getCategory();
        configuredCategories.values().forEach(rate ->
                validateRate(rate, "seller.commission-rate.category"));
        this.sellers = sellers;
        this.defaultRate = configuredDefault.setScale(4, RoundingMode.HALF_UP);
        Map<String, BigDecimal> normalized = new HashMap<>();
        configuredCategories.forEach((key, value) -> normalized.put(
                key.trim().toUpperCase(Locale.ROOT), value.setScale(4, RoundingMode.HALF_UP)));
        this.categoryRates = Map.copyOf(normalized);
    }

    public record CommissionRate(BigDecimal rate, String source) {
    }

    @Transactional
    public BigDecimal setSellerRate(String email, BigDecimal rate) {
        validateRate(rate, "commissionRate");
        Seller seller = sellers.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "vendedor no encontrado"));
        seller.setCommissionRate(rate.setScale(4, RoundingMode.HALF_UP));
        return sellers.save(seller).getCommissionRate();
    }

    /** Comisión resuelta para un vendedor y categoría: vendedor &gt; categoría &gt; global. */
    @Transactional(readOnly = true)
    public CommissionRate rateFor(String sellerId, String category) {
        Seller seller = sellers.findById(sellerId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "vendedor no encontrado"));
        return resolve(seller, category);
    }

    /** Comisión del vendedor sin categoría (para la factura de comisión o-a-p). */
    @Transactional(readOnly = true)
    public CommissionRate sellerRate(String sellerId) {
        return rateFor(sellerId, null);
    }

    public CommissionRate resolve(Seller seller, String category) {
        if (seller.getCommissionRate() != null) {
            return new CommissionRate(seller.getCommissionRate().setScale(4, RoundingMode.HALF_UP),
                    "SELLER");
        }
        if (category != null && !category.isBlank()) {
            BigDecimal categoryRate = categoryRates.get(
                    category.trim().toUpperCase(Locale.ROOT));
            if (categoryRate != null) {
                return new CommissionRate(categoryRate.setScale(4, RoundingMode.HALF_UP),
                        "CATEGORY");
            }
        }
        return new CommissionRate(defaultRate, "GLOBAL");
    }

    private void validateRate(BigDecimal rate, String name) {
        if (rate == null || rate.compareTo(BigDecimal.ZERO) < 0
                || rate.compareTo(BigDecimal.ONE) > 0) {
            throw new IllegalArgumentException(name + " debe estar entre 0 y 1");
        }
    }

    public static String newState() {
        return UUID.randomUUID().toString();
    }
}
