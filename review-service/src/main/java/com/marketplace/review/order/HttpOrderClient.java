package com.marketplace.review.order;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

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
    public VerifiedPurchase verifiedPurchase(String buyerEmail, String productId) {
        return http.get()
                .uri(uri -> uri.path("/api/v1/orders/internal/verified-purchase")
                        .queryParam("buyerEmail", buyerEmail)
                        .queryParam("productId", productId)
                        .build())
                .header("X-Internal-Api-Key", internalApiKey)
                .retrieve()
                .body(VerifiedPurchase.class);
    }
}
