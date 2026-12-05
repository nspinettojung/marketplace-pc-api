package com.marketplace.builder.service;

import java.util.List;

public record BuildInput(String name, String cpuId, String motherboardId,
                         List<RamInput> rams, String gpuId, String psuId) {

    public record RamInput(String productId, int quantity) {
    }
}
