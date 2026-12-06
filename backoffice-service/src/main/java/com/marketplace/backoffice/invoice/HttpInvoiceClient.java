package com.marketplace.backoffice.invoice;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

@Component
public class HttpInvoiceClient implements InvoiceClient {

    private final RestClient http;
    private final String internalApiKey;

    public HttpInvoiceClient(@Value("${invoicing.base-url}") String baseUrl,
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
    public List<InvoiceSnapshot> report(Instant from, Instant to, String type) {
        try {
            InvoiceSnapshot[] body = http.get()
                    .uri(uri -> {
                        uri.path("/api/v1/invoices/internal/report")
                                .queryParam("from", from.toString())
                                .queryParam("to", to.toString());
                        if (type != null) {
                            uri.queryParam("type", type);
                        }
                        return uri.build();
                    })
                    .header("X-Internal-Api-Key", internalApiKey)
                    .retrieve()
                    .body(InvoiceSnapshot[].class);
            return body == null ? List.of() : List.of(body);
        } catch (RestClientException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "el servicio de facturación no está disponible");
        }
    }
}
