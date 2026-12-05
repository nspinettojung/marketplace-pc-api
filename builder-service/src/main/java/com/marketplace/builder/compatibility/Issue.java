package com.marketplace.builder.compatibility;

import java.util.List;

public record Issue(String severity, String code, List<String> components, String message) {
}
