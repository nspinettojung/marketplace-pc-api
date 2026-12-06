package com.marketplace.invoicing.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Secuencia simple por tipo de comprobante para simular la numeración de ARCA.
 * Se bloquea la fila al emitir para que dos facturas no compartan número.
 */
@Entity
@Table(name = "invoice_number_sequences")
public class InvoiceNumberSequence {

    @Id
    @Column(name = "invoice_type")
    private String type;

    @Column(name = "next_value", nullable = false)
    private long nextValue;

    protected InvoiceNumberSequence() {
    }

    public InvoiceNumberSequence(String type, long nextValue) {
        this.type = type;
        this.nextValue = nextValue;
    }

    public long next() {
        nextValue++;
        return nextValue;
    }
}
