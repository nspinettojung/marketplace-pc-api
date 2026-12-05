package com.marketplace.builder.compatibility;

import java.util.List;

public record ValidationResult(String rulesVersion, boolean valid, List<Issue> issues) {
}
