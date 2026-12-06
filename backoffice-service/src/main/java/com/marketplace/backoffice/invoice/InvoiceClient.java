package com.marketplace.backoffice.invoice;

import java.time.Instant;
import java.util.List;

public interface InvoiceClient {

    /**
     * Comprobantes emitidos dentro del rango (extremos inclusivos). Si el tipo
     * es null devuelve todos; si no, solo SALE o COMMISSION.
     */
    List<InvoiceSnapshot> report(Instant from, Instant to, String type);
}
