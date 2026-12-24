package com.marketplace.payment.service;

import com.marketplace.security.InternalApiKeys;
import com.marketplace.payment.gateway.MercadoPagoGateway;
import com.marketplace.payment.model.Payment;
import com.marketplace.payment.model.PaymentMethod;
import com.marketplace.payment.model.PaymentStatus;
import com.marketplace.payment.model.Refund;
import com.marketplace.payment.model.RefundStatus;
import com.marketplace.payment.repository.PaymentRepository;
import com.marketplace.payment.repository.RefundRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class RefundService {

    private static final Logger log = LoggerFactory.getLogger(RefundService.class);
    private static final int MAX_ID_LENGTH = 128;
    private static final Pattern ID_PATTERN = Pattern.compile("[A-Za-z0-9._:-]+");
    private static final int MAX_TEXT_LENGTH = 500;

    private final RefundRepository refunds;
    private final PaymentRepository payments;
    private final MercadoPagoGateway mercadoPago;
    private final String internalApiKey;
    private final Counter refundedCounter;

    public RefundService(RefundRepository refunds, PaymentRepository payments,
                         MercadoPagoGateway mercadoPago,
                         @org.springframework.beans.factory.annotation.Value("${internal.api-key}")
                         String internalApiKey, MeterRegistry meterRegistry) {
        this.refunds = refunds;
        this.payments = payments;
        this.mercadoPago = mercadoPago;
        this.internalApiKey = internalApiKey;
        this.refundedCounter = Counter.builder("marketplace.payments.refunded.total")
                .description("Reembolsos confirmados")
                .register(meterRegistry);
    }

    public record CreateRefundRequest(String paymentId, String returnId, String idempotencyKey,
                                      String requestedBy, BigDecimal amountArs, String reason) {
    }

    public record RefundResponse(String id, String paymentId, String orderId, String returnId,
                                 String idempotencyKey, String requestedBy, String reason,
                                 String status, String method, BigDecimal amountArs,
                                 String providerReference, Instant createdAt, Instant resolvedAt,
                                 String lastError) {
    }

    public record RefundListResponse(List<RefundResponse> items, BigDecimal refundedArs,
                                     BigDecimal remainingArs) {
    }

    /**
     * Crea o devuelve un reembolso idempotente por idempotencyKey.
     * Valida pago aprobado y que la suma de reembolsos no supere el total del pago.
     * Un fallo del proveedor deja el reembolso PENDING/FAILED para reintento.
     */
    @Transactional
    public RefundResponse create(String apiKey, CreateRefundRequest request) {
        requireInternalKey(apiKey);
        if (request == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "el cuerpo es obligatorio");
        }
        requireId(request.paymentId(), "paymentId");
        requireId(request.returnId(), "returnId");
        requireId(request.idempotencyKey(), "idempotencyKey");
        String requestedBy = requireActor(request.requestedBy());
        String reason = requireText(request.reason(), "reason");

        var existing = refunds.findByIdempotencyKey(request.idempotencyKey());
        if (existing.isPresent()) {
            Refund previous = existing.get();
            if (!previous.getPaymentId().equals(request.paymentId())
                    || !previous.getReturnId().equals(request.returnId())
                    || !previous.getRequestedBy().equals(requestedBy)
                    || !reason.equals(previous.getReason())
                    || request.amountArs() == null
                    || previous.getAmountArs().compareTo(request.amountArs()) != 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "la clave de idempotencia ya se usó con otros datos");
            }
            return toResponse(previous);
        }
        if (refunds.findByReturnId(request.returnId()).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "esa devolución ya tiene un reembolso");
        }
        BigDecimal amount = request.amountArs();
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0
                || amount.scale() > 2) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "amountArs debe ser positivo con hasta 2 decimales");
        }

        Payment payment = payments.findById(request.paymentId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "pago no encontrado"));
        if (payment.getStatus() != PaymentStatus.APPROVED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "solo se pueden reembolsar pagos aprobados");
        }
        BigDecimal alreadyRefunded = refunds.sumByPaymentIdAndStatus(payment.getId(),
                RefundStatus.REFUNDED);
        if (alreadyRefunded.add(amount).compareTo(payment.getAmountArs()) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "el reembolso supera el total del pago");
        }

        Instant now = Instant.now();
        Refund refund = new Refund(UUID.randomUUID().toString(), payment.getId(),
                payment.getOrderId(), request.returnId(), request.idempotencyKey(),
                requestedBy, reason, payment.getMethod(), amount, now);
        refund = refunds.save(refund);
        if (refund.getStatus() == RefundStatus.PENDING) {
            executeProvider(refund, payment.getProviderReference());
        } else {
            refundedCounter.increment();
        }
        return toResponse(refund);
    }

    @Transactional
    public RefundResponse retry(String apiKey, String id) {
        requireInternalKey(apiKey);
        Refund refund = refunds.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "reembolso no encontrado"));
        if (refund.getStatus() == RefundStatus.REFUNDED) {
            return toResponse(refund);
        }
        if (refund.getMethod() != PaymentMethod.MERCADO_PAGO) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "los reembolsos por transferencia se registran manualmente");
        }
        Payment payment = payments.findById(refund.getPaymentId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "pago no encontrado"));
        BigDecimal otherRefunded = refunds.findByPaymentIdAndStatus(payment.getId(),
                        RefundStatus.REFUNDED).stream()
                .filter(item -> !item.getId().equals(refund.getId()))
                .map(Refund::getAmountArs)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (otherRefunded.add(refund.getAmountArs()).compareTo(payment.getAmountArs()) > 0) {
            refund.markFailed("el reembolso supera el total del pago");
            return toResponse(refunds.save(refund));
        }
        executeProvider(refund, payment.getProviderReference());
        return toResponse(refund);
    }

    @Transactional(readOnly = true)
    public RefundResponse detail(String apiKey, String id) {
        requireInternalKey(apiKey);
        return toResponse(refunds.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "reembolso no encontrado")));
    }

    @Transactional(readOnly = true)
    public RefundListResponse byPayment(String apiKey, String paymentId) {
        requireInternalKey(apiKey);
        requireId(paymentId, "paymentId");
        Payment payment = payments.findById(paymentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "pago no encontrado"));
        List<RefundResponse> items = refunds.findByPaymentIdAndStatus(paymentId,
                RefundStatus.REFUNDED).stream().map(this::toResponse).toList();
        BigDecimal refunded = refunds.sumByPaymentIdAndStatus(paymentId, RefundStatus.REFUNDED);
        return new RefundListResponse(items, refunded, payment.getAmountArs().subtract(refunded));
    }

    @Transactional
    public void retryPending(String apiKey) {
        requireInternalKey(apiKey);
        for (Refund refund : refunds.findAll()) {
            if (refund.getStatus() == RefundStatus.REFUNDED
                    || refund.getMethod() != PaymentMethod.MERCADO_PAGO) {
                continue;
            }
            try {
                retry(apiKey, refund.getId());
            } catch (RuntimeException exception) {
                log.warn("reintento de reembolso {} falló: {}", refund.getId(),
                        exception.getMessage());
            }
        }
    }

    private void executeProvider(Refund refund, String paymentReference) {
        try {
            String reference = paymentReference == null ? refund.getId() : paymentReference;
            MercadoPagoGateway.RefundResult result = mercadoPago.createRefund(
                    refund.getId(), reference, refund.getAmountArs(), refund.getReason());
            refund.markRefunded(result.reference(), Instant.now());
            refundedCounter.increment();
        } catch (RuntimeException exception) {
            refund.markFailed(message(exception));
            log.warn("reembolso {} pendiente de reintento: {}", refund.getId(), message(exception));
        }
        refunds.save(refund);
    }

    private void requireInternalKey(String apiKey) {
        if (!InternalApiKeys.matches(apiKey, internalApiKey)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "clave interna inválida");
        }
    }

    private String message(RuntimeException exception) {
        String message = exception.getMessage();
        return message == null ? exception.getClass().getSimpleName() : message;
    }

    private RefundResponse toResponse(Refund refund) {
        return new RefundResponse(refund.getId(), refund.getPaymentId(), refund.getOrderId(),
                refund.getReturnId(), refund.getIdempotencyKey(), refund.getRequestedBy(),
                refund.getReason(), refund.getStatus().name(), refund.getMethod().name(),
                refund.getAmountArs(), refund.getProviderReference(), refund.getCreatedAt(),
                refund.getResolvedAt(), refund.getLastError());
    }

    private void requireId(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, field + " es obligatorio");
        }
        String trimmed = value.trim();
        if (!trimmed.equals(value) || trimmed.length() > MAX_ID_LENGTH
                || !ID_PATTERN.matcher(trimmed).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, field + " inválido");
        }
    }

    private String requireActor(String value) {
        if (value == null || value.isBlank() || value.length() > 254
                || !value.trim().equals(value)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "requestedBy inválido");
        }
        return value;
    }

    private String requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, field + " es obligatorio");
        }
        String trimmed = value.trim();
        if (trimmed.length() > MAX_TEXT_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    field + " no puede superar los 500 caracteres");
        }
        return trimmed;
    }
}
