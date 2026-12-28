package com.marketplace.seller.mp;

public interface MercadoPagoAuthClient {

    record TokenResult(String accessToken, String userId) {
    }

    String authorizeUrl(String state);

    TokenResult exchangeCode(String code);
}
