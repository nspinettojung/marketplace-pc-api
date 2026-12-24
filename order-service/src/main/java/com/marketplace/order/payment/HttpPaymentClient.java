package com.marketplace.order.payment;

import com.marketplace.security.InternalApiKeys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.nio.charset.StandardCharsets;
import java.time.Duration;

@Component
public class HttpPaymentClient implements PaymentClient {

    private final RestClient http;
    private final String internalApiKey;

    public HttpPaymentClient(@Value("${payment.base-url}") String baseUrl,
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
    public PaymentSnapshot byOrder(String orderId) {
        return get("/api/v1/payments/internal/by-order/{orderId}", PaymentSnapshot.class, orderId);
    }

    @Override
    public RefundSnapshot createRefund(CreateRefundRequest request) {
        return http.post()
                .uri("/api/v1/payments/internal/refunds")
                .header(InternalApiKeys.HEADER, internalApiKey)
                .body(request)
                .exchange((req, res) -> {
                    int status = res.getStatusCode().value();
                    if (status == 200 || status == 201) {
                        return requireBody(res.bodyTo(RefundSnapshot.class), status);
                    }
                    throw error(status, res);
                });
    }

    @Override
    public RefundSnapshot refund(String refundId) {
        return get("/api/v1/payments/internal/refunds/{id}", RefundSnapshot.class, refundId);
    }

    @Override
    public RefundSnapshot retryRefund(String refundId) {
        return http.post()
                .uri("/api/v1/payments/internal/refunds/{id}/retry", refundId)
                .header(InternalApiKeys.HEADER, internalApiKey)
                .exchange((req, res) -> {
                    int status = res.getStatusCode().value();
                    if (status == 200) {
                        return requireBody(res.bodyTo(RefundSnapshot.class), status);
                    }
                    throw error(status, res);
                });
    }

    private <T> T get(String path, Class<T> type, String... args) {
        return http.get()
                .uri(path, args)
                .header(InternalApiKeys.HEADER, internalApiKey)
                .exchange((req, res) -> {
                    int status = res.getStatusCode().value();
                    if (status == 200) {
                        return requireBody(res.bodyTo(type), status);
                    }
                    throw error(status, res);
                });
    }

    private <T> T requireBody(T body, int status) {
        if (body == null) {
            throw new PaymentClientException(status, "respuesta vacía de payment-service");
        }
        return body;
    }

    private PaymentClientException error(int status, ClientHttpResponse response) {
        String body = "";
        try {
            body = new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8);
        } catch (Exception ignored) {
            // Sin cuerpo legible: basta el código HTTP.
        }
        String message = "payment-service respondió " + status;
        if (!body.isBlank()) {
            message += ": " + body;
        }
        return new PaymentClientException(status, message);
    }
}
