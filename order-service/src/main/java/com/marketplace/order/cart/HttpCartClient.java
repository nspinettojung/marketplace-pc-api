package com.marketplace.order.cart;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class HttpCartClient implements CartClient {

    private final RestClient http;

    public HttpCartClient(@Value("${cart.base-url}") String baseUrl) {
        this.http = RestClient.create(baseUrl);
    }

    @Override
    public CartSnapshot ownCart(String authorization) {
        return http.get()
                .uri("/api/v1/cart")
                .header("Authorization", authorization)
                .retrieve()
                .body(CartSnapshot.class);
    }
}
