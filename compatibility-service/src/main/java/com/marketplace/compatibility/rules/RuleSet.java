package com.marketplace.compatibility.rules;

import java.util.List;

public record RuleSet(String version, List<Rule> rules) {

    public record Rule(String code, String severity, String message, Check check) {
    }

    public record Check(String type, String left, String right, String value, String list,
                        String max, Integer min) {
    }
}
