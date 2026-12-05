package com.marketplace.builder.compatibility;

import java.util.List;

public interface CompatibilityClient {

    ValidationResult validate(String cpuId, String motherboardId, List<RamSelection> rams);
}
