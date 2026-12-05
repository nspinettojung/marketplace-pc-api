package com.marketplace.payment.order;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import org.springframework.web.server.ResponseStatusException;
import java.time.Duration;

@Component
public class HttpOrderClient implements OrderClient {

    private final RestClient http;
    private final String internalApiKey;

    public HttpOrderClient(@Value("${order.base-url}") String baseUrl,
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
    public OrderSnapshot order(String orderId, String authorization) {
        return http.get()
                .uri("/api/v1/orders/{id}", orderId)
                .header("Authorization", authorization)
                .exchange((request, response) -> {
                    int status = response.getStatusCode().value();
                    if (status == 200) {
                        return response.bodyTo(OrderSnapshot.class);
                    }
                    if (status == 401) {
                        throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "token inválido");
                    }
                    if (status == 403) {
                        throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                                "la orden pertenece a otro comprador");
                    }
                    if (status == 404) {
                        throw new ResponseStatusException(HttpStatus.NOT_FOUND, "orden no encontrada");
                    }
                    throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "error consultando la orden");
                });
    }

    @Override
    public void markPaid(String orderId) {
        http.post()
                .uri("/api/v1/orders/{id}/payment", orderId)
                .header("X-Internal-Api-Key", internalApiKey)
                .retrieve()
                .toBodilessEntity();
    }

    @Override
    public void cancel(String orderId) {
        http.post()
                .uri("/api/v1/orders/{id}/cancel", orderId)
                .header("X-Internal-Api-Key", internalApiKey)
                .retrieve()
                .toBodilessEntity();
    }
}
