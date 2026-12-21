package com.marketplace.payment.webhook;

import com.marketplace.payment.api.PaymentController;
import com.marketplace.payment.inventory.InventoryClient;
import com.marketplace.payment.invoicing.InvoiceIssuanceService;
import com.marketplace.payment.model.Payment;
import com.marketplace.payment.model.PaymentStatus;
import com.marketplace.payment.model.WebhookEvent;
import com.marketplace.payment.order.OrderClient;
import com.marketplace.payment.repository.PaymentRepository;
import com.marketplace.payment.repository.WebhookEventRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.Locale;
import java.util.regex.Pattern;

@Service
public class WebhookService {

    private static final int MAX_ID_LENGTH = 128;
    private static final Pattern ID_PATTERN = Pattern.compile("[A-Za-z0-9._:-]+");

    private final PaymentRepository payments;
    private final WebhookEventRepository events;
    private final OrderClient orders;
    private final InventoryClient inventory;
    private final InvoiceIssuanceService invoiceIssuance;
    private final WebhookSignatureVerifier signatures;
    private final Counter approvedPayments;
    private final Counter rejectedPayments;

    public WebhookService(PaymentRepository payments, WebhookEventRepository events,
                          OrderClient orders, InventoryClient inventory,
                          InvoiceIssuanceService invoiceIssuance, WebhookSignatureVerifier signatures,
                          MeterRegistry meterRegistry) {
        this.payments = payments;
        this.events = events;
        this.orders = orders;
        this.inventory = inventory;
        this.invoiceIssuance = invoiceIssuance;
        this.signatures = signatures;
        this.approvedPayments = Counter.builder("marketplace.payments.approved.total")
                .description("Pagos aprobados por webhook")
                .register(meterRegistry);
        this.rejectedPayments = Counter.builder("marketplace.payments.rejected.total")
                .description("Pagos rechazados por webhook")
                .register(meterRegistry);
    }

    /**
     * Devuelve true si el evento se proceso y false si ya habia sido recibido.
     */
    @Transactional
    public boolean process(PaymentController.WebhookRequest request, String signature,
                           String requestId) {
        if (request == null || request.eventId() == null || request.eventId().isBlank()
                || request.paymentId() == null || request.paymentId().isBlank()
                || request.status() == null || request.status().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "webhook incompleto");
        }
        requireId(request.eventId(), "eventId");
        requireId(request.paymentId(), "paymentId");
        if (request.status().length() > 50) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "estado de pago invalido");
        }
        if (!signatures.isValid(request.paymentId(), requestId, signature)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "firma invalida");
        }
        if (events.existsById(request.eventId())) {
            return false;
        }

        Payment payment = payments.findById(request.paymentId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "pago no encontrado"));
        switch (request.status().toLowerCase(Locale.ROOT)) {
            case "approved" -> approve(payment);
            case "rejected", "cancelled" -> reject(payment);
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "estado de pago invalido");
        }
        payments.save(payment);
        events.save(new WebhookEvent(request.eventId(), Instant.now()));
        return true;
    }

    private void approve(Payment payment) {
        if (payment.getStatus() == PaymentStatus.APPROVED) {
            return;
        }
        if (payment.getStatus() == PaymentStatus.REJECTED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "el pago ya fue rechazado");
        }
        inventory.confirm(payment.getOrderId());
        orders.markPaid(payment.getOrderId());
        payment.approve();
        invoiceIssuance.issueOrEnqueue(payment.getOrderId(), payment.getId());
        approvedPayments.increment();
    }

    /**
     * Un rechazo no libera el stock ni cancela la orden: la reserva sigue activa
     * hasta su TTL para que el comprador pueda reintentar con un pago nuevo.
     */
    private void reject(Payment payment) {
        if (payment.getStatus() == PaymentStatus.PENDING) {
            payment.reject();
            rejectedPayments.increment();
        }
    }

    private void requireId(String value, String field) {
        String trimmed = value.trim();
        if (!trimmed.equals(value) || trimmed.length() > MAX_ID_LENGTH
                || !ID_PATTERN.matcher(trimmed).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, field + " inválido");
        }
    }
}