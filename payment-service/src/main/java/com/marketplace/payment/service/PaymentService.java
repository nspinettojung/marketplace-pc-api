package com.marketplace.payment.service;

import com.marketplace.security.InternalApiKeys;
import com.marketplace.payment.gateway.MercadoPagoGateway;
import com.marketplace.payment.model.Payment;
import com.marketplace.payment.model.PaymentMethod;
import com.marketplace.payment.model.PaymentStatus;
import com.marketplace.payment.model.PaymentSplitLine;
import com.marketplace.payment.order.OrderClient;
import com.marketplace.payment.order.OrderSnapshot;
import com.marketplace.payment.repository.PaymentRepository;
import com.marketplace.payment.repository.PaymentSplitLineRepository;
import com.marketplace.payment.service.SplitService.SplitResult;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class PaymentService {

    private static final int MAX_ID_LENGTH = 128;
    private static final Pattern ID_PATTERN = Pattern.compile("[A-Za-z0-9._:-]+");

    private final PaymentRepository payments;
    private final PaymentSplitLineRepository splitLines;
    private final OrderClient orders;
    private final MercadoPagoGateway mercadoPago;
    private final SplitService splits;
    private final String transferAlias;
    private final String transferCbu;
    private final String transferHolder;
    private final long transferExpiryHours;
    private final String internalApiKey;

    public PaymentService(PaymentRepository payments, PaymentSplitLineRepository splitLines,
                          OrderClient orders, MercadoPagoGateway mercadoPago, SplitService splits,
                          @Value("${payment.transfer.alias}") String transferAlias,
                          @Value("${payment.transfer.cbu}") String transferCbu,
                          @Value("${payment.transfer.holder}") String transferHolder,
                          @Value("${payment.transfer.expiry-hours}") long transferExpiryHours,
                          @Value("${internal.api-key}") String internalApiKey) {
        this.payments = payments;
        this.splitLines = splitLines;
        this.orders = orders;
        this.mercadoPago = mercadoPago;
        this.splits = splits;
        this.transferAlias = transferAlias;
        this.transferCbu = transferCbu;
        this.transferHolder = transferHolder;
        this.transferExpiryHours = transferExpiryHours;
        this.internalApiKey = internalApiKey;
    }

    @Transactional
    public Payment create(String buyerEmail, String authorization, String orderId, String rawMethod) {
        requireId(orderId, "orderId");
        PaymentMethod method = method(rawMethod);
        OrderSnapshot order = orders.order(orderId, authorization);
        if (order == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "orden no encontrada");
        }
        if (!order.buyerEmail().equals(buyerEmail)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "la orden pertenece a otro comprador");
        }
        if (!"PENDING_PAYMENT".equals(order.status())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "la orden no está pendiente de pago");
        }
        if (payments.existsByOrderIdAndStatus(orderId, PaymentStatus.APPROVED)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "la orden ya tiene un pago aprobado");
        }
        Optional<Payment> pending = payments.findFirstByOrderIdAndMethodAndStatus(
                orderId, method, PaymentStatus.PENDING);
        if (pending.isPresent()) {
            return pending.get();
        }

        Payment payment = new Payment(UUID.randomUUID().toString(), orderId, buyerEmail, method,
                PaymentStatus.PENDING, order.totalArs(), Instant.now());
        if (method == PaymentMethod.TRANSFER) {
            payment.transferTo(transferAlias, transferCbu, transferHolder,
                    payment.getCreatedAt().plus(transferExpiryHours, ChronoUnit.HOURS));
        } else {
            SplitResult split = splits.calculate(order);
            MercadoPagoGateway.Preference preference = mercadoPago.createPreference(
                    payment.getId(), payment.getAmountArs(), "Orden " + orderId,
                    split.gatewayLines());
            payment.preference(preference.preferenceId(), preference.initPoint());
            payments.save(payment);
            splitLines.saveAll(splits.persist(payment.getId(), split));
            return payment;
        }
        return payments.save(payment);
    }

    @Transactional(readOnly = true)
    public List<PaymentSplitLine> splitByPayment(String paymentId, String apiKey) {
        requireInternalKey(apiKey);
        requireId(paymentId, "paymentId");
        return splitLines.findByPaymentIdOrderBySubOrderIdAsc(paymentId);
    }

    @Transactional(readOnly = true)
    public Payment get(String buyerEmail, String id) {
        requireId(id, "id");
        Payment payment = payments.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "pago no encontrado"));
        if (!payment.getBuyerEmail().equals(buyerEmail)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "el pago pertenece a otro comprador");
        }
        return payment;
    }

    @Transactional(readOnly = true)
    public Payment internalByOrder(String orderId, String apiKey) {
        requireInternalKey(apiKey);
        requireId(orderId, "orderId");
        return payments.findFirstByOrderIdAndStatus(orderId, PaymentStatus.APPROVED)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "pago aprobado no encontrado para la orden"));
    }

    private void requireInternalKey(String apiKey) {
        if (!InternalApiKeys.matches(apiKey, internalApiKey)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "clave interna inválida");
        }
    }

    private PaymentMethod method(String rawMethod) {
        if (rawMethod == null || rawMethod.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "method es obligatorio");
        }
        try {
            return PaymentMethod.valueOf(rawMethod.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "método de pago inválido");
        }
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
}
