package com.marketplace.order.inventory;

import java.util.List;

public interface InventoryClient {

    /**
     * Reserva stock para la orden. Lanza {@link ReservationConflictException} si no alcanza.
     */
    void reserve(String orderId, List<ReservationItem> items);
}
