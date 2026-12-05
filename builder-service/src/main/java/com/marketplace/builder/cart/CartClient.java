package com.marketplace.builder.cart;

import java.util.List;

public interface CartClient {

    CartSnapshot createAndAdd(String authorization, List<CartLine> lines);
}
