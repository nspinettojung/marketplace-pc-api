package com.marketplace.payment.invoicing;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;

@Component
public class HttpInvoicingClient implements InvoicingClient {

    private final RestClient http;
    private final String internalApiKey;

    public HttpInvoicingClient(@Value("${invoicing.base-url}") String baseUrl,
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
    public void issue(String orderId, String paymentId) {
        http.post()
                .uri("/api/v1/invoices/internal/issue")
                .header("X-Internal-Api-Key", internalApiKey)
                .contentType(MediaType.APPLICATION_JSON)
                .body(new IssueRequest(orderId, paymentId))
                .retrieve()
                .toBodilessEntity();
    }

    record IssueRequest(String orderId, String paymentId) {
    }
}
