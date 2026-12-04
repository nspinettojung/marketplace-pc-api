package com.marketplace.compatibility.service;

import java.util.List;

public record ValidationResult(String rulesVersion, boolean valid, List<Issue> issues) {
}
