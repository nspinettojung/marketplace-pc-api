package com.marketplace.seller.catalog;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.time.Duration;

@Component
public class HttpCatalogClient implements CatalogClient {

    private final RestClient http;
    private final String internalApiKey;

    public HttpCatalogClient(@Value("${catalog.base-url}") String baseUrl,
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
    public OfferSnapshot createOffer(String sellerId, String productId, BigDecimal priceArs, int stock) {
        return http.post()
                .uri("/api/v1/catalog/offers")
                .header("X-Internal-Api-Key", internalApiKey)
                .body(new CreateOfferRequest(productId, sellerId, priceArs, stock))
                .exchange((request, response) -> {
                    int status = response.getStatusCode().value();
                    if (status == 201) {
                        return response.bodyTo(OfferSnapshot.class);
                    }
                    throw failure(status);
                });
    }

    @Override
    public OfferSnapshot updateOffer(String sellerId, String offerId, BigDecimal priceArs, int stock) {
        return http.put()
                .uri("/api/v1/catalog/offers/{offerId}", offerId)
                .header("X-Internal-Api-Key", internalApiKey)
                .body(new UpdateOfferRequest(sellerId, priceArs, stock))
                .exchange((request, response) -> {
                    int status = response.getStatusCode().value();
                    if (status == 200) {
                        return response.bodyTo(OfferSnapshot.class);
                    }
                    throw failure(status);
                });
    }

    @Override
    public List<OfferSnapshot> offersBySeller(String sellerId) {
        return http.get()
                .uri("/api/v1/catalog/sellers/{sellerId}/offers", sellerId)
                .header("X-Internal-Api-Key", internalApiKey)
                .exchange((request, response) -> {
                    int status = response.getStatusCode().value();
                    if (status != 200) {
                        throw failure(status);
                    }
                    OfferSnapshot[] offers = response.bodyTo(OfferSnapshot[].class);
                    return offers == null ? List.<OfferSnapshot>of() : Arrays.asList(offers);
                });
    }

    private RuntimeException failure(int status) {
        return switch (status) {
            case 400, 401, 403, 404, 409 -> new CatalogException(status,
                    "el catálogo rechazó la operación");
            default -> new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "error comunicándose con el catálogo");
        };
    }

    record CreateOfferRequest(String productId, String sellerId, BigDecimal priceArs, int stock) {
    }

    record UpdateOfferRequest(String sellerId, BigDecimal priceArs, int stock) {
    }
}
