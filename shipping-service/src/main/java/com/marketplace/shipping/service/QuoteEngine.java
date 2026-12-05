package com.marketplace.shipping.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

@Component
public class QuoteEngine {

    private static final Pattern POSTAL_CODE = Pattern.compile("^\\d{4}[A-Za-z]{0,3}$");
    private static final int MAX_WEIGHT_GRAMS = 50_000;
    private static final int MAX_DIMENSION_CM = 200;

    private final BigDecimal correoBase;
    private final BigDecimal correoPerKg;
    private final int correoDays;
    private final BigDecimal andreaniBase;
    private final BigDecimal andreaniPerKg;
    private final int andreaniDays;
    private final BigDecimal cabaMultiplier;
    private final BigDecimal gbaMultiplier;
    private final BigDecimal interiorMultiplier;

    public QuoteEngine(
            @Value("${shipping.correo.base-ars}") BigDecimal correoBase,
            @Value("${shipping.correo.per-kg-ars}") BigDecimal correoPerKg,
            @Value("${shipping.correo.days}") int correoDays,
            @Value("${shipping.andreani.base-ars}") BigDecimal andreaniBase,
            @Value("${shipping.andreani.per-kg-ars}") BigDecimal andreaniPerKg,
            @Value("${shipping.andreani.days}") int andreaniDays,
            @Value("${shipping.zone.caba-multiplier}") BigDecimal cabaMultiplier,
            @Value("${shipping.zone.gba-multiplier}") BigDecimal gbaMultiplier,
            @Value("${shipping.zone.interior-multiplier}") BigDecimal interiorMultiplier) {
        this.correoBase = correoBase;
        this.correoPerKg = correoPerKg;
        this.correoDays = correoDays;
        this.andreaniBase = andreaniBase;
        this.andreaniPerKg = andreaniPerKg;
        this.andreaniDays = andreaniDays;
        this.cabaMultiplier = cabaMultiplier;
        this.gbaMultiplier = gbaMultiplier;
        this.interiorMultiplier = interiorMultiplier;
    }

    public record QuoteRequest(String destinationPostalCode, Integer weightGrams,
                               Integer lengthCm, Integer widthCm, Integer heightCm) {
    }

    public record Quote(String destinationPostalCode, String zone, int billableWeightGrams,
                        List<Option> options) {
    }

    public record Option(String carrier, String service, String deliveryType, BigDecimal priceArs,
                         int estimatedDays, String pickupAddress) {
    }

    private record Zone(String name, BigDecimal multiplier, String branchAddress) {
    }

    public Quote quote(QuoteRequest request) {
        if (request == null) {
            throw new InvalidShipmentException("la cotización es obligatoria");
        }
        String postalCode = request.destinationPostalCode();
        if (postalCode == null || !POSTAL_CODE.matcher(postalCode.trim()).matches()) {
            throw new InvalidShipmentException(
                    "destinationPostalCode debe tener 4 dígitos (y hasta 3 letras opcionales)");
        }
        int weight = positive(request.weightGrams(), "weightGrams", MAX_WEIGHT_GRAMS);
        int length = positive(request.lengthCm(), "lengthCm", MAX_DIMENSION_CM);
        int width = positive(request.widthCm(), "widthCm", MAX_DIMENSION_CM);
        int height = positive(request.heightCm(), "heightCm", MAX_DIMENSION_CM);

        Zone zone = zone(postalCode.trim());
        int billableKg = billableKg(weight, length, width, height);

        List<Option> options = List.of(
                new Option("CORREO_ARGENTINO", "DOMICILIO", "HOME_DELIVERY",
                        price(correoBase, correoPerKg, billableKg, zone.multiplier()),
                        correoDays, null),
                new Option("ANDREANI", "DOMICILIO", "HOME_DELIVERY",
                        price(andreaniBase, andreaniPerKg, billableKg, zone.multiplier()),
                        andreaniDays, null),
                new Option("PICKUP_BRANCH", "SUCURSAL", "PICKUP_BRANCH",
                        BigDecimal.ZERO, 1, zone.branchAddress()),
                new Option("PICKUP_SELLER", "VENDEDOR", "PICKUP_SELLER",
                        BigDecimal.ZERO, 0, null));
        return new Quote(postalCode.trim(), zone.name(), billableKg * 1000, options);
    }

    public Option option(Quote quote, String carrier) {
        String normalized = carrier == null ? "" : carrier.trim().toUpperCase(Locale.ROOT);
        return quote.options().stream()
                .filter(option -> option.carrier().equals(normalized))
                .findFirst()
                .orElseThrow(() -> new InvalidShipmentException(
                        "carrier inválido: " + carrier));
    }

    private Zone zone(String postalCode) {
        int numeric = Integer.parseInt(postalCode.substring(0, 4));
        if (numeric >= 1000 && numeric <= 1499) {
            return new Zone("CABA", cabaMultiplier, "Av. Corrientes 1234, CABA");
        }
        if (numeric >= 1500 && numeric <= 1999) {
            return new Zone("GBA", gbaMultiplier, "Av. Calchaquí 3950, Quilmes");
        }
        return new Zone("INTERIOR", interiorMultiplier, "Sucursal del correo de la ciudad");
    }

    private int billableKg(int weightGrams, int lengthCm, int widthCm, int heightCm) {
        int actual = (int) Math.ceil(weightGrams / 1000.0);
        int volumetric = (int) Math.ceil((double) lengthCm * widthCm * heightCm / 5000.0);
        return Math.max(1, Math.max(actual, volumetric));
    }

    private BigDecimal price(BigDecimal base, BigDecimal perKg, int billableKg, BigDecimal multiplier) {
        return base.add(perKg.multiply(BigDecimal.valueOf(billableKg)))
                .multiply(multiplier)
                .setScale(0, RoundingMode.HALF_UP);
    }

    private int positive(Integer value, String field, int max) {
        if (value == null || value <= 0) {
            throw new InvalidShipmentException(field + " debe ser mayor a 0");
        }
        if (value > max) {
            throw new InvalidShipmentException(field + " no puede superar " + max);
        }
        return value;
    }
}
