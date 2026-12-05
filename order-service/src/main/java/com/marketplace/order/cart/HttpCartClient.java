package com.marketplace.order.cart;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import java.time.Duration;

@Component
public class HttpCartClient implements CartClient {

    private final RestClient http;

    public HttpCartClient(@Value("${cart.base-url}") String baseUrl,
                             @Value("${http.connect-timeout:2s}") Duration connectTimeout,
                             @Value("${http.read-timeout:5s}") Duration readTimeout) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(connectTimeout);
        factory.setReadTimeout(readTimeout);
        this.http = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
    }

    @Override
    public CartSnapshot ownCart(String authorization) {
        return http.get()
                .uri("/api/v1/cart")
                .header("Authorization", authorization)
                .retrieve()
                .body(CartSnapshot.class);
    }

    @Override
    public void clear(String authorization) {
        http.delete()
                .uri("/api/v1/cart/items")
                .header("Authorization", authorization)
                .retrieve()
                .toBodilessEntity();
    }
}
