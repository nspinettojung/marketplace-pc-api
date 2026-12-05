package com.marketplace.shipping.order;

import com.marketplace.shipping.service.InvalidShipmentException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.nio.charset.StandardCharsets;
import java.time.Duration;

@Component
public class HttpOrderClient implements OrderClient {

    private final RestClient http;
    private final String internalApiKey;

    public HttpOrderClient(@Value("${order.base-url}") String baseUrl,
                           @Value("${internal.api-key}") String internalApiKey,
                             @Value("${http.connect-timeout:2s}") Duration connectTimeout,
                             @Value("${http.read-timeout:5s}") Duration readTimeout) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(connectTimeout);
        factory.setReadTimeout(readTimeout);
        this.http = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
        this.internalApiKey = internalApiKey;
    }

    private record StatusRequest(String status) {
    }

    @Override
    public SubOrderSnapshot subOrder(String subOrderId) {
        try {
            return http.get()
                    .uri("/api/v1/orders/sub-orders/{id}", subOrderId)
                    .header("X-Internal-Api-Key", internalApiKey)
                    .exchange((request, response) -> {
                        int status = response.getStatusCode().value();
                        if (status == 200) {
                            return response.bodyTo(SubOrderSnapshot.class);
                        }
                        if (status == 404) {
                            throw new SubOrderNotFoundException(subOrderId);
                        }
                        throw new OrderUnavailableException();
                    });
        } catch (RestClientException exception) {
            throw new OrderUnavailableException();
        }
    }

    @Override
    public void updateStatus(String subOrderId, String status) {
        try {
            http.patch()
                    .uri("/api/v1/orders/sub-orders/{id}/status", subOrderId)
                    .header("X-Internal-Api-Key", internalApiKey)
                    .body(new StatusRequest(status))
                    .exchange((request, response) -> {
                        int code = response.getStatusCode().value();
                        if (code >= 200 && code < 300) {
                            return response.bodyTo(SubOrderSnapshot.class);
                        }
                        if (code == 404) {
                            throw new SubOrderNotFoundException(subOrderId);
                        }
                        if (code == 409) {
                            throw new OrderStatusConflictException(
                                    "order-service rechazó el cambio de estado: " + body(response));
                        }
                        if (code == 400) {
                            throw new InvalidShipmentException(
                                    "order-service rechazó el estado: " + body(response));
                        }
                        throw new OrderUnavailableException();
                    });
        } catch (RestClientException exception) {
            throw new OrderUnavailableException();
        }
    }

    private String body(ClientHttpResponse response) {
        try {
            return new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8);
        } catch (Exception exception) {
            return "sin detalle";
        }
    }
}
