package com.marketplace.seller.mp;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import java.time.Duration;
import java.util.Map;

/**
 * OAuth de Mercado Pago para vincular la cuenta del vendedor.
 * Sin credenciales configuradas se usa LocalSandboxMercadoPagoAuthClient.
 */
public class HttpMercadoPagoAuthClient implements MercadoPagoAuthClient {

    private final RestClient http;
    private final String clientId;
    private final String clientSecret;
    private final String redirectUri;

    public HttpMercadoPagoAuthClient(
            @Value("${mercadopago.auth.client-id:}") String clientId,
            @Value("${mercadopago.auth.client-secret:}") String clientSecret,
            @Value("${mercadopago.auth.redirect-uri:http://localhost:8086/api/v1/sellers/me/mercadopago/callback}")
            String redirectUri,
            @Value("${http.connect-timeout:2s}") Duration connectTimeout,
            @Value("${http.read-timeout:5s}") Duration readTimeout) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(connectTimeout);
        factory.setReadTimeout(readTimeout);
        this.http = RestClient.builder()
                .baseUrl("https://api.mercadopago.com")
                .requestFactory(factory)
                .build();
        this.clientId = clientId;
        this.redirectUri = redirectUri;
        this.clientSecret = clientSecret;
    }

    @Override
    public String authorizeUrl(String state) {
        return UriComponentsBuilder.fromUriString("https://auth.mercadopago.com.ar/authorization")
                .queryParam("client_id", clientId)
                .queryParam("response_type", "code")
                .queryParam("platform_id", "mp")
                .queryParam("redirect_uri", redirectUri)
                .queryParam("state", state)
                .build()
                .toUriString();
    }

    @Override
    @SuppressWarnings("unchecked")
    public TokenResult exchangeCode(String code) {
        Map<String, Object> response = http.post()
                .uri("/oauth/token")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body("grant_type=authorization_code&client_id=" + clientId
                        + "&client_secret=" + clientSecret
                        + "&code=" + code
                        + "&redirect_uri=" + redirectUri)
                .retrieve()
                .body(Map.class);
        if (response == null || response.get("access_token") == null
                || response.get("user_id") == null) {
            throw new IllegalStateException("Mercado Pago no devolvió las credenciales OAuth");
        }
        return new TokenResult(String.valueOf(response.get("access_token")),
                String.valueOf(response.get("user_id")));
    }
}
