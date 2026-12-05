package com.marketplace.compatibility.catalog;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import org.springframework.web.client.RestClientException;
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
