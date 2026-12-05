package com.marketplace.shipping.seller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import org.springframework.web.client.RestClientException;
import java.time.Duration;

@Component
public class HttpSellerClient implements SellerClient {

    private final RestClient http;

    public HttpSellerClient(@Value("${seller.base-url}") String baseUrl,
                             @Value("${http.connect-timeout:2s}") Duration connectTimeout,
                             @Value("${http.read-timeout:5s}") Duration readTimeout) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(connectTimeout);
        factory.setReadTimeout(readTimeout);
        this.http = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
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
                            throw new SellerNotFoundException();
                        }
                        throw new SellerUnavailableException();
                    });
        } catch (RestClientException exception) {
            throw new SellerUnavailableException();
        }
    }
}
