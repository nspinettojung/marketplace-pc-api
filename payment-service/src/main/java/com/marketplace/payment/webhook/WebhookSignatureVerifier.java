package com.marketplace.payment.webhook;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;

@Component
public class WebhookSignatureVerifier {

    private final byte[] secret;

    public WebhookSignatureVerifier(@Value("${mercadopago.webhook-secret}") String secret) {
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
    }

    /**
     * Valida el header `x-signature` de Mercado Pago:
     * `ts=<epoch>,v1=<hmac>` sobre `id:<paymentId>;request-id:<requestId>;ts:<ts>;`.
     */
    public boolean isValid(String paymentId, String requestId, String header) {
        if (paymentId == null || requestId == null || header == null) {
            return false;
        }
        String ts = null;
        String v1 = null;
        for (String part : header.split(",")) {
            String[] keyValue = part.trim().split("=", 2);
            if (keyValue.length != 2) {
                continue;
            }
            if (keyValue[0].equals("ts")) {
                ts = keyValue[1];
            } else if (keyValue[0].equals("v1")) {
                v1 = keyValue[1];
            }
        }
        if (ts == null || v1 == null) {
            return false;
        }
        byte[] expected = hmac("id:" + paymentId + ";request-id:" + requestId + ";ts:" + ts + ";");
        byte[] provided;
        try {
            provided = HexFormat.of().parseHex(v1);
        } catch (IllegalArgumentException exception) {
            return false;
        }
        return MessageDigest.isEqual(expected, provided);
    }

    private byte[] hmac(String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
        } catch (Exception exception) {
            throw new IllegalStateException("no se pudo calcular la firma", exception);
        }
    }
}
