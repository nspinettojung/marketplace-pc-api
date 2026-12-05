package com.marketplace.order.catalog;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import java.time.Duration;

@Component
public class HttpCatalogClient implements CatalogClient {

    private final RestClient http;

    public HttpCatalogClient(@Value("${catalog.base-url}") String baseUrl,
                             @Value("${http.connect-timeout:2s}") Duration connectTimeout,
                             @Value("${http.read-timeout:5s}") Duration readTimeout) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(connectTimeout);
        factory.setReadTimeout(readTimeout);
        this.http = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
    }

    @Override
    public OfferSnapshot offer(String offerId) {
        return http.get()
                .uri("/api/v1/catalog/offers/{offerId}", offerId)
                .exchange((request, response) -> response.getStatusCode().value() == 404
                        ? null
                        : response.bodyTo(OfferSnapshot.class));
    }
}
