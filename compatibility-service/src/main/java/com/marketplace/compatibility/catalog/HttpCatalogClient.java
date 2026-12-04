package com.marketplace.compatibility.catalog;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class HttpCatalogClient implements CatalogClient {

    private final RestClient http;

    public HttpCatalogClient(@Value("${catalog.base-url}") String baseUrl) {
        this.http = RestClient.create(baseUrl);
    }

    @Override
    public CatalogComponent findComponent(String componentId) {
        try {
            return http.get()
                    .uri("/api/v1/catalog/components/{id}", componentId)
                    .exchange((request, response) -> {
                        int status = response.getStatusCode().value();
                        if (status == 200) {
                            return response.bodyTo(CatalogComponent.class);
                        }
                        if (status == 404) {
                            throw new ComponentNotFoundException(componentId);
                        }
                        throw new CatalogUnavailableException();
                    });
        } catch (RestClientException exception) {
            throw new CatalogUnavailableException();
        }
    }
}
