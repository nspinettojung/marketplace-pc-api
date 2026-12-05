package com.marketplace.inventory.catalog;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;
import java.time.Duration;

@Component
public class HttpCatalogStockClient implements CatalogStockClient {

    private final RestClient http;
    private final String internalApiKey;

    public HttpCatalogStockClient(@Value("${catalog.base-url}") String baseUrl,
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
    public OfferStock offer(String offerId) {
        return http.get()
                .uri("/api/v1/catalog/offers/{offerId}", offerId)
                .exchange((request, response) -> response.getStatusCode().value() == 404
                        ? null
                        : response.bodyTo(OfferStock.class));
    }

    @Override
    public OfferStock decrease(String offerId, int quantity) {
        return http.post()
                .uri("/api/v1/catalog/offers/{offerId}/stock/decrease", offerId)
                .header("X-Internal-Api-Key", internalApiKey)
                .body(Map.of("quantity", quantity))
                .exchange((request, response) -> {
                    int status = response.getStatusCode().value();
                    if (status == 200) {
                        return response.bodyTo(OfferStock.class);
                    }
                    if (status == 409) {
                        throw new CatalogStockConflictException();
                    }
                    throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                            "error descontando stock en catálogo");
                });
    }
}
