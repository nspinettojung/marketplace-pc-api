package com.marketplace.payment.gateway;

import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Consulta de movimientos aprobados y reembolsos en la API de Mercado Pago.
 * Sin credenciales sandbox la validación real queda manual (se usa el stub local).
 */
public class HttpMercadoPagoMovementsGateway implements MercadoPagoMovementsGateway {

    private final RestClient http;

    public HttpMercadoPagoMovementsGateway(String accessToken) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(Duration.ofSeconds(5));
        this.http = RestClient.builder()
                .baseUrl("https://api.mercadopago.com")
                .defaultHeader("Authorization", "Bearer " + accessToken)
                .requestFactory(factory)
                .build();
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<Movement> movementsFor(LocalDate date) {
        Map<String, Object> search = http.get()
                .uri(uri -> uri.path("/v1/payments/search")
                        .queryParam("range", date + "," + date)
                        .queryParam("sort", "date_created")
                        .queryParam("criteria", "asc")
                        .queryParam("limit", 100)
                        .build())
                .retrieve()
                .body(Map.class);
        if (search == null) {
            throw new IllegalStateException("Mercado Pago no devolvió movimientos");
        }
        List<Map<String, Object>> results =
                (List<Map<String, Object>>) search.getOrDefault("results", List.of());
        List<Movement> movements = new ArrayList<>();
        for (Map<String, Object> payment : results) {
            if (!"approved".equals(payment.get("status"))) {
                continue;
            }
            String reference = text(payment.get("external_reference"));
            if (reference == null) {
                continue;
            }
            movements.add(new Movement(reference, PAYMENT,
                    decimal(payment.get("transaction_amount")),
                    instant(payment.get("date_created"))));
            String paymentId = text(payment.get("id"));
            if (paymentId == null) {
                continue;
            }
            movements.addAll(refundsOf(paymentId));
        }
        return movements;
    }

    @SuppressWarnings("unchecked")
    private List<Movement> refundsOf(String paymentId) {
        Map<String, Object> response = http.get()
                .uri("/v1/payments/{id}/refunds", paymentId)
                .retrieve()
                .body(Map.class);
        if (response == null) {
            return List.of();
        }
        List<Map<String, Object>> results =
                (List<Map<String, Object>>) response.getOrDefault("results", List.of());
        List<Movement> movements = new ArrayList<>();
        for (Map<String, Object> refund : results) {
            Map<String, Object> metadata = (Map<String, Object>) refund.get("metadata");
            String reference = metadata == null ? null : text(metadata.get("refund_id"));
            if (reference == null) {
                reference = text(refund.get("id"));
            }
            if (reference == null) {
                continue;
            }
            movements.add(new Movement(reference, REFUND,
                    decimal(refund.get("amount")), instant(refund.get("date_created"))));
        }
        return movements;
    }

    private String text(Object value) {
        return value == null ? null : value.toString();
    }

    private BigDecimal decimal(Object value) {
        return value == null ? BigDecimal.ZERO : new BigDecimal(value.toString());
    }

    private Instant instant(Object value) {
        if (value == null) {
            return Instant.EPOCH;
        }
        return OffsetDateTime.parse(value.toString()).toInstant();
    }
}
