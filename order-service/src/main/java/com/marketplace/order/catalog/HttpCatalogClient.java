package com.marketplace.order.catalog;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class HttpCatalogClient implements CatalogClient {

    private final RestClient http;

    public HttpCatalogClient(@Value("${catalog.base-url}") String baseUrl) {
        this.http = RestClient.create(baseUrl);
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
