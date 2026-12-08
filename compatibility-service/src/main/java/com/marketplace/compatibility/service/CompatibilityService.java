package com.marketplace.compatibility.service;

import com.marketplace.compatibility.catalog.CatalogClient;
import com.marketplace.compatibility.catalog.CatalogComponent;
import com.marketplace.compatibility.rules.RuleEngine;
import com.marketplace.compatibility.rules.RuleSet;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

@Service
public class CompatibilityService {

    private static final int MAX_ID_LENGTH = 128;
    private static final Pattern ID_PATTERN = Pattern.compile("[A-Za-z0-9._:-]+");
    private static final int MAX_RAM_ITEMS = 20;
    private static final int MAX_QUANTITY = 999;

    public record RuleSummary(String code, String severity, String message) {
    }

    public record RulesView(String version, List<RuleSummary> rules) {
    }

    private final CatalogClient catalog;
    private final RuleSet ruleSet;
    private final RuleEngine engine;

    public CompatibilityService(CatalogClient catalog, RuleSet ruleSet, RuleEngine engine) {
        this.catalog = catalog;
        this.ruleSet = ruleSet;
        this.engine = engine;
    }

    public ValidationResult validate(String cpuId, String motherboardId, List<RamItem> ramItems) {
        if (isBlank(cpuId) || isBlank(motherboardId)) {
            throw new InvalidBuildException("cpuId y motherboardId son obligatorios");
        }
        requireId(cpuId, "cpuId");
        requireId(motherboardId, "motherboardId");
        List<RamItem> items = ramItems == null ? List.of() : ramItems;
        if (items.size() > MAX_RAM_ITEMS) {
            throw new InvalidBuildException(
                    "no se pueden validar más de " + MAX_RAM_ITEMS + " módulos de RAM");
        }
        for (RamItem item : items) {
            if (item == null || isBlank(item.productId())) {
                throw new InvalidBuildException("cada RAM debe tener productId");
            }
            requireId(item.productId(), "rams.productId");
            if (item.quantity() < 1 || item.quantity() > MAX_QUANTITY) {
                throw new InvalidBuildException(
                        "la cantidad de RAM debe estar entre 1 y " + MAX_QUANTITY);
            }
        }

        CatalogComponent cpu = find(cpuId, "CPU", "cpuId");
        CatalogComponent motherboard = find(motherboardId, "MOTHERBOARD", "motherboardId");
        List<RuleEngine.Ram> rams = new ArrayList<>();
        for (RamItem item : items) {
            rams.add(new RuleEngine.Ram(find(item.productId(), "RAM", "rams"), item.quantity()));
        }

        requireSpecifications(cpu, "socket", "series");
        requireSpecifications(motherboard, "socket", "supported_cpu_series",
                "bios_supports_series");
        if (!rams.isEmpty()) {
            requireSpecifications(motherboard, "memory_type", "memory_slots", "max_memory_gb",
                    "max_memory_speed_mhz");
            for (RuleEngine.Ram ram : rams) {
                requireSpecifications(ram.component(), "memory_type", "modules", "capacity_gb",
                        "speed_mhz");
            }
        }

        List<Issue> issues = engine.evaluate(ruleSet,
                new RuleEngine.Build(cpu, motherboard, rams));
        boolean valid = issues.stream().noneMatch(issue -> "ERROR".equals(issue.severity()));
        return new ValidationResult(ruleSet.version(), valid, issues);
    }

    public RulesView rules() {
        List<RuleSummary> rules = ruleSet.rules().stream()
                .map(rule -> new RuleSummary(rule.code(), rule.severity(), rule.message()))
                .toList();
        return new RulesView(ruleSet.version(), rules);
    }

    private CatalogComponent find(String componentId, String category, String field) {
        CatalogComponent component = catalog.findComponent(componentId);
        if (component.category() == null || !category.equalsIgnoreCase(component.category())) {
            throw new InvalidBuildException(field + " debe ser de categoría " + category);
        }
        return component;
    }

    private void requireSpecifications(CatalogComponent component, String... attributes) {
        List<String> missing = new ArrayList<>();
        for (String attribute : attributes) {
            if (isBlank(component.specification(attribute))) {
                missing.add(attribute);
            }
        }
        if (!missing.isEmpty()) {
            throw new InvalidBuildException("faltan atributos en " + component.id() + ": "
                    + String.join(", ", missing));
        }
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private void requireId(String value, String field) {
        String trimmed = value.trim();
        if (!trimmed.equals(value) || trimmed.length() > MAX_ID_LENGTH
                || !ID_PATTERN.matcher(trimmed).matches()) {
            throw new InvalidBuildException(field + " inválido");
        }
    }
}
