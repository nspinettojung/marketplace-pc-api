package com.marketplace.gateway;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.List;

/**
 * Ajustes operativos del gateway, todos sobreescribibles por variables de entorno.
 */
@Component
public class GatewaySettings {

    private final List<String> allowedOrigins;
    private final List<String> allowedMethods;
    private final List<String> allowedHeaders;
    private final List<String> exposedHeaders;
    private final double requestsPerSecond;
    private final int burst;
    private final String maxRequestSize;

    public GatewaySettings(
            @Value("${gateway.cors.allowed-origins}") String allowedOrigins,
            @Value("${gateway.cors.allowed-methods}") String allowedMethods,
            @Value("${gateway.cors.allowed-headers}") String allowedHeaders,
            @Value("${gateway.cors.exposed-headers}") String exposedHeaders,
            @Value("${gateway.rate-limit.rps}") double requestsPerSecond,
            @Value("${gateway.rate-limit.burst}") int burst,
            @Value("${gateway.request.max-size}") String maxRequestSize) {
        this.allowedOrigins = split(allowedOrigins);
        this.allowedMethods = split(allowedMethods);
        this.allowedHeaders = split(allowedHeaders);
        this.exposedHeaders = split(exposedHeaders);
        if (requestsPerSecond <= 0 || burst < 1) {
            throw new IllegalArgumentException("gateway.rate-limit requiere rps > 0 y burst >= 1");
        }
        this.requestsPerSecond = requestsPerSecond;
        this.burst = burst;
        this.maxRequestSize = maxRequestSize;
    }

    public List<String> allowedOrigins() {
        return allowedOrigins;
    }

    public List<String> allowedMethods() {
        return allowedMethods;
    }

    public List<String> allowedHeaders() {
        return allowedHeaders;
    }

    public List<String> exposedHeaders() {
        return exposedHeaders;
    }

    public double requestsPerSecond() {
        return requestsPerSecond;
    }

    public int burst() {
        return burst;
    }

    public String maxRequestSize() {
        return maxRequestSize;
    }

    private static List<String> split(String value) {
        return Arrays.stream(value.split(","))
                .map(String::trim)
                .filter(item -> !item.isEmpty())
                .toList();
    }
}
