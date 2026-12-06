package com.marketplace.invoicing.order;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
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
    public OrderSnapshot order(String orderId) {
        try {
            return http.get()
                    .uri("/api/v1/orders/internal/{id}", orderId)
                    .header("X-Internal-Api-Key", internalApiKey)
                    .exchange((request, response) -> {
                        int status = response.getStatusCode().value();
                        if (status == 200) {
                            return response.bodyTo(OrderSnapshot.class);
                        }
                        if (status == 404) {
                            return null;
                        }
                        throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                                "error consultando la orden");
                    });
        } catch (RestClientException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "el servicio de órdenes no está disponible");
        }
    }
}
