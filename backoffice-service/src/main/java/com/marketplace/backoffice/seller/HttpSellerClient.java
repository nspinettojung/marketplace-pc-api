package com.marketplace.backoffice.seller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.stream.Collectors;

@Component
public class HttpSellerClient implements SellerClient {

    private final RestClient http;
    private final String internalApiKey;

    public HttpSellerClient(@Value("${seller.base-url}") String baseUrl,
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
    public List<SellerSnapshot> byIds(Collection<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        String joined = ids.stream().sorted().collect(Collectors.joining(","));
        try {
            SellerSnapshot[] body = http.get()
                    .uri(uri -> uri.path("/api/v1/sellers/internal")
                            .queryParam("ids", joined)
                            .build())
                    .header("X-Internal-Api-Key", internalApiKey)
                    .retrieve()
                    .body(SellerSnapshot[].class);
            return body == null ? List.of() : List.of(body);
        } catch (RestClientException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "el servicio de vendedores no está disponible");
        }
    }
}
