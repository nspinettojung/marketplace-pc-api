package com.marketplace.builder.cart;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.List;
import java.time.Duration;

@Component
public class HttpCartClient implements CartClient {

    private final RestClient http;

    public HttpCartClient(@Value("${cart.base-url}") String baseUrl,
                             @Value("${http.connect-timeout:2s}") Duration connectTimeout,
                             @Value("${http.read-timeout:5s}") Duration readTimeout) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(connectTimeout);
        factory.setReadTimeout(readTimeout);
        this.http = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
    }

    private record AddItemRequest(String offerId, int quantity) {
    }

    private record ReplaceCartRequest(List<AddItemRequest> items) {
    }

    @Override
    public CartSnapshot replaceCart(String authorization, List<CartLine> lines) {
        try {
            return http.put()
                    .uri("/api/v1/carts")
                    .header("Authorization", authorization)
                    .body(new ReplaceCartRequest(lines.stream()
                            .map(line -> new AddItemRequest(line.offerId(), line.quantity()))
                            .toList()))
                    .exchange((request, response) -> {
                        requireCartStatus(response);
                        return response.bodyTo(CartSnapshot.class);
                    });
        } catch (RestClientException exception) {
            throw new CartUnavailableException();
        }
    }

    private void requireCartStatus(ClientHttpResponse response) {
        int status;
        try {
            status = response.getStatusCode().value();
        } catch (Exception exception) {
            throw new CartUnavailableException();
        }
        if (status >= 200 && status < 300) {
            return;
        }
        if (status == 400 || status == 401 || status == 404 || status == 409) {
            throw new CartConflictException("el carrito rechazó la conversión: " + body(response));
        }
        throw new CartUnavailableException();
    }

    private String body(ClientHttpResponse response) {
        try {
            return new String(response.getBody().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception exception) {
            return "sin detalle";
        }
    }
}
