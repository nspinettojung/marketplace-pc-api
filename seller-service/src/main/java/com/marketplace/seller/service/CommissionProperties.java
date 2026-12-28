package com.marketplace.seller.service;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;

@ConfigurationProperties(prefix = "seller.commission-rate")
public class CommissionProperties {

    private BigDecimal defaultRate = new BigDecimal("0.05");
    private Map<String, BigDecimal> category = new HashMap<>();

    public BigDecimal getDefaultRate() {
        return defaultRate;
    }

    public void setDefaultRate(BigDecimal defaultRate) {
        this.defaultRate = defaultRate;
    }

    public Map<String, BigDecimal> getCategory() {
        return category;
    }

    public void setCategory(Map<String, BigDecimal> category) {
        this.category = category;
    }
}
