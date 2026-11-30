package com.marketplace.order.cart;

import java.math.BigDecimal;
import java.util.List;

public record CartSnapshot(String id, List<CartItemSnapshot> items, BigDecimal total) {
}
