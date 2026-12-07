package com.marketplace.payment.invoicing;

import com.marketplace.payment.model.PendingInvoiceIssuance;
import com.marketplace.payment.repository.PendingInvoiceIssuanceRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClientException;

import java.time.Instant;
import java.util.List;

@Service
public class InvoiceIssuanceService {

    private static final Logger log = LoggerFactory.getLogger(InvoiceIssuanceService.class);

    private final InvoicingClient invoicing;
    private final PendingInvoiceIssuanceRepository pending;

    public InvoiceIssuanceService(InvoicingClient invoicing,
                                  PendingInvoiceIssuanceRepository pending) {
        this.invoicing = invoicing;
        this.pending = pending;
    }

    /**
     * Intenta emitir la factura de una orden ya pagada. Si invoicing no responde,
     * deja un pendiente para reintento: el pago sigue aprobado (no se revierte).
     */
    @Transactional
    public void issueOrEnqueue(String orderId, String paymentId) {
        try {
            invoicing.issue(orderId, paymentId);
            pending.deleteById(orderId);
        } catch (RestClientException exception) {
            PendingInvoiceIssuance issuance = pending.findById(orderId)
                    .map(existing -> {
                        existing.registerFailure(Instant.now(), message(exception));
                        return existing;
                    })
                    .orElseGet(() -> new PendingInvoiceIssuance(orderId, paymentId,
                            Instant.now(), message(exception)));
            pending.save(issuance);
            log.warn("facturación pendiente para orden {} (pago {}): {}", orderId, paymentId,
                    message(exception));
        }
    }

    @Transactional
    public void retryPending() {
        List<String> orderIds = pending.findAll().stream()
                .map(PendingInvoiceIssuance::getOrderId)
                .toList();
        for (String orderId : orderIds) {
            retryOne(orderId);
        }
    }

    @Transactional
    public void retryOne(String orderId) {
        PendingInvoiceIssuance issuance = pending.findById(orderId).orElse(null);
        if (issuance == null) {
            return;
        }
        try {
            invoicing.issue(issuance.getOrderId(), issuance.getPaymentId());
            pending.deleteById(orderId);
            log.info("facturación emitida en reintento para orden {}", orderId);
        } catch (RestClientException exception) {
            issuance.registerFailure(Instant.now(), message(exception));
            pending.save(issuance);
            log.warn("reintento de facturación falló para orden {}: {}", orderId,
                    message(exception));
        }
    }

    private String message(RestClientException exception) {
        String message = exception.getMessage();
        return message == null ? exception.getClass().getSimpleName() : message;
    }
}
