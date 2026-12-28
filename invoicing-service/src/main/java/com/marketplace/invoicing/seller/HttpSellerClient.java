package com.marketplace.invoicing.seller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

import org.springframework.web.util.UriUtils;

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
    public SellerSnapshot byId(String sellerId) {
        try {
            return http.get()
                    .uri("/api/v1/sellers/internal/{id}", sellerId)
                    .header("X-Internal-Api-Key", internalApiKey)
                    .exchange((request, response) -> {
                        int status = response.getStatusCode().value();
                        if (status == 200) {
                            return response.bodyTo(SellerSnapshot.class);
                        }
                        if (status == 404) {
                            return null;
                        }
                        throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                                "error consultando el vendedor");
                    });
        } catch (RestClientException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "el servicio de vendedores no está disponible");
        }
    }

    @Override
    public SellerSnapshot me(String authorization) {
        try {
            return http.get()
                    .uri("/api/v1/sellers/me")
                    .header("Authorization", authorization)
                    .exchange((request, response) -> {
                        int status = response.getStatusCode().value();
                        if (status == 200) {
                            return response.bodyTo(SellerSnapshot.class);
                        }
                        if (status == 401 || status == 403 || status == 404) {
                            return null;
                        }
                        throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                                "error consultando el vendedor");
                    });
        } catch (RestClientException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "el servicio de vendedores no está disponible");
        }
    }

    @Override
    public CommissionProfile commission(String sellerId, String category) {
        String path = "/api/v1/sellers/internal/" + sellerId + "/commission"
                + (category == null || category.isBlank() ? ""
                        : "?category=" + UriUtils.encodeQueryParam(category, StandardCharsets.UTF_8));
        try {
            return http.get()
                    .uri(path)
                    .header("X-Internal-Api-Key", internalApiKey)
                    .exchange((request, response) -> {
                        int status = response.getStatusCode().value();
                        if (status == 200) {
                            var view = response.bodyTo(CommissionView.class);
                            return view == null ? null
                                    : new CommissionProfile(view.commissionRate(), view.source());
                        }
                        if (status == 404) {
                            return null;
                        }
                        throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                                "error consultando la comisión del vendedor");
                    });
        } catch (RestClientException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "el servicio de vendedores no está disponible");
        }
    }

    private record CommissionView(BigDecimal commissionRate, String source) {
    }
}
