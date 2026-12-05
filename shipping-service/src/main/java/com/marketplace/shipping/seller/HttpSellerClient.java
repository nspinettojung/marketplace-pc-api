package com.marketplace.shipping.seller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class HttpSellerClient implements SellerClient {

    private final RestClient http;

    public HttpSellerClient(@Value("${seller.base-url}") String baseUrl) {
        this.http = RestClient.create(baseUrl);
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
