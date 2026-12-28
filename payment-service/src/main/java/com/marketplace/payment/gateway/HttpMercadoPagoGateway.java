package com.marketplace.payment.gateway;

import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Integración real con la API de preferencias de Mercado Pago.
 * Se usa solo cuando hay un access token configurado; el split armado aquí
 * requiere validación manual con credenciales sandbox.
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
    public Preference createPreference(String paymentId, BigDecimal amountArs, String description,
                                       List<SplitLine> splitLines) {
        List<SplitLine> lines = splitLines == null ? List.of() : splitLines;
        List<Map<String, Object>> items = new ArrayList<>();
        if (lines.isEmpty()) {
            items.add(Map.of(
                    "title", description,
                    "quantity", 1,
                    "unit_price", amountArs,
                    "currency_id", "ARS"));
        } else {
            for (SplitLine line : lines) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("title", description + " - " + line.subOrderId());
                item.put("quantity", 1);
                item.put("unit_price", line.grossArs());
                item.put("currency_id", "ARS");
                if (line.mpUserId() != null) {
                    item.put("marketplace_fee", line.commissionArs());
                }
                items.add(item);
            }
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("items", items);
        body.put("external_reference", paymentId);
        body.put("notification_url", notificationUrl);
        if (!lines.isEmpty() && lines.stream().allMatch(line -> line.mpUserId() != null)) {
            List<Map<String, Object>> split = new ArrayList<>();
            for (SplitLine line : lines) {
                split.add(Map.of(
                        "amount", line.sellerAmountArs(),
                        "external_or_id", line.mpUserId(),
                        "reference", line.subOrderId()));
            }
            body.put("split", split);
        }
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
                "reason", reason,
                "metadata", Map.of("refund_id", refundId));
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
