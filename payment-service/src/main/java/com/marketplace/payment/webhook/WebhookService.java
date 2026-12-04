package com.marketplace.payment.webhook;

import com.marketplace.payment.api.PaymentController;
import com.marketplace.payment.inventory.InventoryClient;
import com.marketplace.payment.model.Payment;
import com.marketplace.payment.model.PaymentStatus;
import com.marketplace.payment.model.WebhookEvent;
import com.marketplace.payment.order.OrderClient;
import com.marketplace.payment.repository.PaymentRepository;
import com.marketplace.payment.repository.WebhookEventRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.Locale;

@Service
public class WebhookService {

    private final PaymentRepository payments;
    private final WebhookEventRepository events;
    private final OrderClient orders;
    private final InventoryClient inventory;
    private final WebhookSignatureVerifier signatures;

    public WebhookService(PaymentRepository payments, WebhookEventRepository events,
                          OrderClient orders, InventoryClient inventory,
                          WebhookSignatureVerifier signatures) {
        this.payments = payments;
        this.events = events;
        this.orders = orders;
        this.inventory = inventory;
        this.signatures = signatures;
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
        if (!signatures.isValid(request.paymentId(), requestId, signature)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "firma inválida");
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
                    "estado de pago inválido");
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
    }

    private void reject(Payment payment) {
        if (payment.getStatus() == PaymentStatus.PENDING) {
            inventory.release(payment.getOrderId());
            orders.cancel(payment.getOrderId());
            payment.reject();
        }
    }
}
