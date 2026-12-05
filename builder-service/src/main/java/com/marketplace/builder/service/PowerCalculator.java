package com.marketplace.builder.service;

import com.marketplace.builder.catalog.CatalogComponent;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

@Component
public class PowerCalculator {

    public record Ram(CatalogComponent component, int quantity) {
    }

    private final BigDecimal psuMargin;

    public PowerCalculator(@Value("${builder.psu-margin:0.25}") BigDecimal psuMargin) {
        if (psuMargin == null || psuMargin.signum() < 0) {
            throw new IllegalArgumentException("builder.psu-margin no puede ser negativo");
        }
        this.psuMargin = psuMargin;
    }

    public int estimatedW(CatalogComponent cpu, List<Ram> rams, CatalogComponent gpu) {
        long total = number(cpu, "tdp_w");
        if (gpu != null) {
            total += number(gpu, "tdp_w");
        }
        total += 75;
        for (Ram ram : rams) {
            total += number(ram.component(), "modules") * ram.quantity() * 5L;
        }
        return Math.toIntExact(total);
    }

    public int recommendedPsuW(int estimatedW) {
        BigDecimal raw = BigDecimal.valueOf(estimatedW).multiply(BigDecimal.ONE.add(psuMargin));
        BigDecimal steps = raw.divide(BigDecimal.valueOf(50), 0, RoundingMode.CEILING);
        return steps.multiply(BigDecimal.valueOf(50)).intValueExact();
    }

    public long number(CatalogComponent component, String attribute) {
        String value = component.specification(attribute);
        if (value == null || value.isBlank()) {
            throw new InvalidBuildException("faltan atributos en " + component.id() + ": " + attribute);
        }
        try {
            long parsed = Long.parseLong(value.trim());
            if (parsed < 0) {
                throw new NumberFormatException();
            }
            return parsed;
        } catch (NumberFormatException exception) {
            throw new InvalidBuildException("atributo inválido en " + component.id() + ": " + attribute);
        }
    }
}
