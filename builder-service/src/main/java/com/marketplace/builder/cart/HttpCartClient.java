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

    @Override
    public CartSnapshot createAndAdd(String authorization, List<CartLine> lines) {
        try {
            CartSnapshot cart = http.post()
                    .uri("/api/v1/carts")
                    .header("Authorization", authorization)
                    .exchange((request, response) -> {
                        requireCartStatus(response);
                        return response.bodyTo(CartSnapshot.class);
                    });
            for (CartLine line : lines) {
                cart = http.post()
                        .uri("/api/v1/carts/{id}/items", cart.id())
                        .header("Authorization", authorization)
                        .body(new AddItemRequest(line.offerId(), line.quantity()))
                        .exchange((request, response) -> {
                            requireCartStatus(response);
                            return response.bodyTo(CartSnapshot.class);
                        });
            }
            return cart;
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
        if (status == 400 || status == 404 || status == 409) {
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
