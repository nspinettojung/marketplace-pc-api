package com.marketplace.compatibility.service;

import com.marketplace.compatibility.catalog.CatalogClient;
import com.marketplace.compatibility.catalog.CatalogComponent;
import com.marketplace.compatibility.rules.RuleEngine;
import com.marketplace.compatibility.rules.RuleSet;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class CompatibilityService {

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
        List<RamItem> items = ramItems == null ? List.of() : ramItems;
        for (RamItem item : items) {
            if (item == null || isBlank(item.productId())) {
                throw new InvalidBuildException("cada RAM debe tener productId");
            }
            if (item.quantity() < 1) {
                throw new InvalidBuildException("la cantidad de RAM debe ser mayor a 0");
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
}
