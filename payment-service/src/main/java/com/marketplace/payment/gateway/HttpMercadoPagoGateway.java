package com.marketplace.payment.gateway;

import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.time.Duration;

/**
 * Integración real con la API de preferencias de Mercado Pago.
 * Se usa solo cuando hay un access token configurado.
 */
public class HttpMercadoPagoGateway implements MercadoPagoGateway {

    private final RestClient http;
    private final String notificationUrl;

    public HttpMercadoPagoGateway(String accessToken, String notificationUrl) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(Duration.ofSeconds(5));
        this.http = RestClient.builder()
                .baseUrl("https://api.mercadopago.com")
                .defaultHeader("Authorization", "Bearer " + accessToken)
                .requestFactory(factory)
                .build();
        this.notificationUrl = notificationUrl;
    }

    @Override
    @SuppressWarnings("unchecked")
    public Preference createPreference(String paymentId, BigDecimal amountArs, String description) {
        Map<String, Object> body = Map.of(
                "items", List.of(Map.of(
                        "title", description,
                        "quantity", 1,
                        "unit_price", amountArs,
                        "currency_id", "ARS")),
                "external_reference", paymentId,
                "notification_url", notificationUrl);
        Map<String, Object> response = http.post()
                .uri("/checkout/preferences")
                .body(body)
                .retrieve()
                .body(Map.class);
        if (response == null) {
            throw new IllegalStateException("Mercado Pago no devolvió la preferencia");
        }
        String initPoint = response.get("sandbox_init_point") != null
                ? response.get("sandbox_init_point").toString()
                : String.valueOf(response.get("init_point"));
        return new Preference(String.valueOf(response.get("id")), initPoint);
    }

    @Override
    @SuppressWarnings("unchecked")
    public RefundResult createRefund(String refundId, String paymentReference, BigDecimal amountArs,
                                     String reason) {
        Map<String, Object> body = Map.of(
                "amount", amountArs,
                "reason", reason);
        Map<String, Object> response = http.post()
                .uri("/v1/payments/{id}/refunds", paymentReference)
                .body(body)
                .retrieve()
                .body(Map.class);
        if (response == null || response.get("id") == null) {
            throw new IllegalStateException("Mercado Pago no devolvió el reembolso");
        }
        return new RefundResult(String.valueOf(response.get("id")));
    }
}
