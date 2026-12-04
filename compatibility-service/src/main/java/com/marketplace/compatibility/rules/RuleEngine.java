package com.marketplace.compatibility.rules;

import com.marketplace.compatibility.catalog.CatalogComponent;
import com.marketplace.compatibility.service.InvalidBuildException;
import com.marketplace.compatibility.service.Issue;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

@Component
public class RuleEngine {

    public record Ram(CatalogComponent component, int quantity) {
    }

    public record Build(CatalogComponent cpu, CatalogComponent motherboard, List<Ram> rams) {
    }

    public List<Issue> evaluate(RuleSet ruleSet, Build build) {
        Map<String, String> context = context(build);
        List<Issue> issues = new ArrayList<>();
        for (RuleSet.Rule rule : ruleSet.rules()) {
            Issue issue = evaluateRule(rule, build, context);
            if (issue != null) {
                issues.add(issue);
            }
        }
        issues.sort(Comparator.comparingInt(issue -> severityRank(issue.severity())));
        return issues;
    }

    private Issue evaluateRule(RuleSet.Rule rule, Build build, Map<String, String> context) {
        return switch (rule.check().type()) {
            case "ATTRIBUTE_EQUALS" -> attributeEquals(rule, build, context);
            case "ATTRIBUTE_IN_LIST" -> attributeInList(rule, build, context);
            case "RAM_ATTRIBUTE_EQUALS" -> ramAttributeEquals(rule, build, context);
            case "RAM_SUM_LTE" -> ramSumLte(rule, build, context);
            case "RAM_MAX_LTE" -> ramMaxLte(rule, build, context);
            case "RAM_TOTAL_MODULES_GTE" -> ramTotalModulesGte(rule, build, context);
            default -> throw new IllegalStateException(
                    "tipo de regla desconocido: " + rule.check().type());
        };
    }

    private Issue attributeEquals(RuleSet.Rule rule, Build build, Map<String, String> context) {
        String left = value(build, rule.check().left());
        String right = value(build, rule.check().right());
        if (left.equalsIgnoreCase(right)) {
            return null;
        }
        return issue(rule, List.of(build.cpu().id(), build.motherboard().id()), Map.of(),
                context);
    }

    private Issue attributeInList(RuleSet.Rule rule, Build build, Map<String, String> context) {
        String value = value(build, rule.check().value());
        List<String> supported = csv(build.motherboard(), rule.check().list());
        boolean contained = supported.stream().anyMatch(item -> item.equalsIgnoreCase(value));
        if (contained) {
            return null;
        }
        return issue(rule, List.of(build.cpu().id(), build.motherboard().id()), Map.of(),
                context);
    }

    private Issue ramAttributeEquals(RuleSet.Rule rule, Build build, Map<String, String> context) {
        String expected = value(build, rule.check().right());
        List<Ram> mismatched = build.rams().stream()
                .filter(ram -> !String.valueOf(value(ram.component(), rule.check().left()))
                        .equalsIgnoreCase(expected))
                .toList();
        if (mismatched.isEmpty()) {
            return null;
        }
        List<String> components = new ArrayList<>();
        components.add(build.motherboard().id());
        mismatched.forEach(ram -> components.add(ram.component().id()));
        String actual = value(mismatched.get(0).component(), rule.check().left());
        return issue(rule, distinct(components), Map.of("ram.memory_type", actual), context);
    }

    private Issue ramSumLte(RuleSet.Rule rule, Build build, Map<String, String> context) {
        if (build.rams().isEmpty()) {
            return null;
        }
        long total = build.rams().stream()
                .mapToLong(ram -> number(ram.component(), rule.check().value()) * ram.quantity())
                .sum();
        long maximum = number(build.motherboard(), rule.check().max());
        if (total <= maximum) {
            return null;
        }
        return issue(rule, ramComponents(build), Map.of(), context);
    }

    private Issue ramMaxLte(RuleSet.Rule rule, Build build, Map<String, String> context) {
        if (build.rams().isEmpty()) {
            return null;
        }
        long maximum = number(build.motherboard(), rule.check().max());
        List<Ram> tooFast = build.rams().stream()
                .filter(ram -> number(ram.component(), rule.check().value()) > maximum)
                .toList();
        if (tooFast.isEmpty()) {
            return null;
        }
        long fastest = tooFast.stream()
                .mapToLong(ram -> number(ram.component(), rule.check().value()))
                .max()
                .orElse(maximum);
        List<String> components = new ArrayList<>();
        components.add(build.motherboard().id());
        tooFast.forEach(ram -> components.add(ram.component().id()));
        return issue(rule, distinct(components),
                Map.of("ram.speed_mhz", String.valueOf(fastest)), context);
    }

    private Issue ramTotalModulesGte(RuleSet.Rule rule, Build build, Map<String, String> context) {
        if (build.rams().isEmpty()) {
            return null;
        }
        long modules = build.rams().stream()
                .mapToLong(ram -> number(ram.component(), "modules") * ram.quantity())
                .sum();
        int minimum = rule.check().min() == null ? 0 : rule.check().min();
        if (modules >= minimum) {
            return null;
        }
        return issue(rule, ramComponents(build), Map.of(), context);
    }

    private Map<String, String> context(Build build) {
        Map<String, String> context = new HashMap<>();
        addSpecifications(context, "cpu", build.cpu());
        addSpecifications(context, "mobo", build.motherboard());
        if (!build.rams().isEmpty()) {
            long modules = build.rams().stream()
                    .mapToLong(ram -> number(ram.component(), "modules") * ram.quantity())
                    .sum();
            long capacity = build.rams().stream()
                    .mapToLong(ram -> number(ram.component(), "capacity_gb") * ram.quantity())
                    .sum();
            long speed = build.rams().stream()
                    .mapToLong(ram -> number(ram.component(), "speed_mhz"))
                    .max()
                    .orElse(0);
            context.put("ram.modules", String.valueOf(modules));
            context.put("ram.capacity_gb", String.valueOf(capacity));
            context.put("ram.speed_mhz", String.valueOf(speed));
            context.put("ram.memory_type", build.rams().get(0).component()
                    .specification("memory_type"));
        }
        return context;
    }

    private void addSpecifications(Map<String, String> context, String slot, CatalogComponent component) {
        if (component.specifications() == null) {
            return;
        }
        component.specifications().forEach((attribute, value) ->
                context.put(slot + "." + attribute, value));
    }

    private Issue issue(RuleSet.Rule rule, List<String> components,
                        Map<String, String> overrides, Map<String, String> context) {
        Map<String, String> values = new HashMap<>(context);
        values.putAll(overrides);
        String message = rule.message();
        for (Map.Entry<String, String> entry : values.entrySet()) {
            message = message.replace("{" + entry.getKey() + "}", String.valueOf(entry.getValue()));
        }
        return new Issue(rule.severity(), rule.code(), components, message);
    }

    private String value(Build build, String reference) {
        String[] parts = reference.split("\\.", 2);
        if (parts.length != 2) {
            throw new IllegalStateException("referencia de atributo inválida: " + reference);
        }
        return switch (parts[0]) {
            case "cpu" -> value(build.cpu(), reference);
            case "mobo" -> value(build.motherboard(), reference);
            default -> throw new IllegalStateException("slot inválido: " + reference);
        };
    }

    private String value(CatalogComponent component, String reference) {
        String attribute = reference.contains(".")
                ? reference.substring(reference.indexOf('.') + 1)
                : reference;
        String value = component.specification(attribute);
        return value == null ? "" : value.trim();
    }

    private List<String> csv(CatalogComponent component, String reference) {
        String attribute = reference.contains(".")
                ? reference.substring(reference.indexOf('.') + 1)
                : reference;
        String raw = component.specification(attribute);
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        List<String> values = new ArrayList<>();
        for (String item : raw.split(",")) {
            if (!item.isBlank()) {
                values.add(item.trim());
            }
        }
        return values;
    }

    private long number(CatalogComponent component, String reference) {
        String attribute = reference.contains(".")
                ? reference.substring(reference.indexOf('.') + 1)
                : reference;
        String raw = component.specification(attribute);
        try {
            return Long.parseLong(raw == null ? "" : raw.trim());
        } catch (NumberFormatException exception) {
            throw new InvalidBuildException("atributo numérico inválido en "
                    + component.id() + ": " + attribute);
        }
    }

    private List<String> ramComponents(Build build) {
        List<String> components = new ArrayList<>();
        build.rams().forEach(ram -> components.add(ram.component().id()));
        return distinct(components);
    }

    private List<String> distinct(List<String> values) {
        return List.copyOf(new LinkedHashSet<>(values));
    }

    private int severityRank(String severity) {
        return switch (severity) {
            case "ERROR" -> 0;
            case "WARNING" -> 1;
            default -> 2;
        };
    }
}
