package com.marketplace.shipping.seller;

public interface SellerClient {

    SellerSnapshot me(String authorization);
}
