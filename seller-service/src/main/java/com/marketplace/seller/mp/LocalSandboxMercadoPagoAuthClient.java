package com.marketplace.seller.mp;

import org.springframework.web.util.UriComponentsBuilder;

/**
 * Stub OAuth local: devuelve una URL de autorización simulada y un mpUserId
 * determinístico a partir del código, sin credenciales de Mercado Pago.
 */
public class LocalSandboxMercadoPagoAuthClient implements MercadoPagoAuthClient {

    private final String redirectUri;

    public LocalSandboxMercadoPagoAuthClient(String redirectUri) {
        this.redirectUri = redirectUri;
    }

    @Override
    public String authorizeUrl(String state) {
        return UriComponentsBuilder.fromUriString(redirectUri)
                .queryParam("sandbox_authorize", "1")
                .queryParam("state", state)
                .build()
                .toUriString();
    }

    @Override
    public TokenResult exchangeCode(String code) {
        String sanitized = code.replaceAll("[^A-Za-z0-9._:-]", "");
        if (sanitized.isBlank()) {
            throw new IllegalArgumentException("código OAuth inválido");
        }
        return new TokenResult("sandbox-token-" + sanitized, "mp-" + sanitized);
    }
}
