package com.marketplace.backoffice.order;

import java.time.Instant;
import java.util.List;

public interface OrderClient {

    /**
     * Órdenes creadas dentro del rango (extremos inclusivos).
     */
    List<OrderSnapshot> report(Instant from, Instant to);
}
