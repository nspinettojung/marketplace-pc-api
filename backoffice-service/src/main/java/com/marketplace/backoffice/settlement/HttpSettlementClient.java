package com.marketplace.backoffice.settlement;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

@Component
public class HttpSettlementClient implements SettlementClient {

    private final RestClient http;
    private final String internalApiKey;

    public HttpSettlementClient(@Value("${order.base-url}") String baseUrl,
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
    public SettlementSnapshot settlement(Instant from, Instant to) {
        try {
            SettlementSnapshot body = http.get()
                    .uri(uri -> {
                        var builder = uri.path("/api/v1/orders/internal/settlement");
                        if (from != null) {
                            builder.queryParam("from", from.toString());
                        }
                        if (to != null) {
                            builder.queryParam("to", to.toString());
                        }
                        return builder.build();
                    })
                    .header("X-Internal-Api-Key", internalApiKey)
                    .retrieve()
                    .body(SettlementSnapshot.class);
            return body == null
                    ? new SettlementSnapshot(0, List.of(), BigDecimal.ZERO)
                    : body;
        } catch (RestClientException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "el servicio de órdenes no está disponible");
        }
    }
}
