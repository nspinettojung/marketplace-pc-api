package com.marketplace.compatibility.service;

import java.util.List;

public record Issue(String severity, String code, List<String> components, String message) {
}
