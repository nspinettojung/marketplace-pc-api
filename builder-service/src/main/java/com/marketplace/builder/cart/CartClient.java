package com.marketplace.builder.cart;

import java.util.List;

public interface CartClient {

    CartSnapshot replaceCart(String authorization, List<CartLine> lines);
}
