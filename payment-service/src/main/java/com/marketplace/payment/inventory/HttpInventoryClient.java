package com.marketplace.payment.inventory;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import org.springframework.web.server.ResponseStatusException;
import java.time.Duration;

@Component
public class HttpInventoryClient implements InventoryClient {

    private final RestClient http;
    private final String internalApiKey;

    public HttpInventoryClient(@Value("${inventory.base-url}") String baseUrl,
                               @Value("${internal.api-key}") String internalApiKey,
                             @Value("${http.connect-timeout:2s}") Duration connectTimeout,
                             @Value("${http.read-timeout:5s}") Duration readTimeout) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(connectTimeout);
        factory.setReadTimeout(readTimeout);
        this.http = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
        this.internalApiKey = internalApiKey;
    }

    @Override
    public void confirm(String orderId) {
        post("/api/v1/inventory/reservations/{orderId}/confirm", orderId);
    }

    @Override
    public void release(String orderId) {
        post("/api/v1/inventory/reservations/{orderId}/release", orderId);
    }

    private void post(String path, String orderId) {
        http.post()
                .uri(path, orderId)
                .header("X-Internal-Api-Key", internalApiKey)
                .exchange((request, response) -> {
                    int status = response.getStatusCode().value();
                    if (status == 200) {
                        return null;
                    }
                    if (status == 404 || status == 409) {
                        throw new ResponseStatusException(HttpStatus.CONFLICT,
                                "la reserva de stock ya no está disponible");
                    }
                    throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                            "error actualizando la reserva de stock");
                });
    }
}
