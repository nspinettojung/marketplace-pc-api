package com.marketplace.order.inventory;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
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
    public void reserve(String orderId, List<ReservationItem> items) {
        http.post()
                .uri("/api/v1/inventory/reservations")
                .header("X-Internal-Api-Key", internalApiKey)
                .body(new ReserveRequest(orderId, items))
                .exchange((request, response) -> {
                    int status = response.getStatusCode().value();
                    if (status == 200 || status == 201) {
                        return null;
                    }
                    if (status == 409) {
                        ConflictBody body = response.bodyTo(ConflictBody.class);
                        throw new ReservationConflictException(body == null ? List.of() : body.issues());
                    }
                    throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                            "error reservando stock");
                });
    }

    record ReserveRequest(String orderId, List<ReservationItem> items) {
    }

    record ConflictBody(List<Map<String, Object>> issues) {
    }
}
