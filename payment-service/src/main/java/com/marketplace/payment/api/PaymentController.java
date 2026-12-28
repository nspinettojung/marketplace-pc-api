package com.marketplace.payment.api;

import com.marketplace.payment.model.Payment;
import com.marketplace.payment.model.PaymentMethod;
import com.marketplace.payment.model.PaymentSplitLine;
import com.marketplace.payment.service.PaymentService;
import com.marketplace.payment.webhook.WebhookService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/api/v1/payments")
public class PaymentController {

    private final PaymentService payments;
    private final WebhookService webhooks;

    public PaymentController(PaymentService payments, WebhookService webhooks) {
        this.payments = payments;
        this.webhooks = webhooks;
    }

    public record CreateRequest(String orderId, String method) {
    }

    public record WebhookRequest(String eventId, String paymentId, String status) {
    }

    public record TransferResponse(String alias, String cbu, String holder) {
    }

    public record WebhookResponse(String status) {
    }

    public record PaymentResponse(String id, String orderId, String method, String status,
                                  BigDecimal amountArs, Instant createdAt, Instant expiresAt,
                                  String preferenceId, String initPoint, TransferResponse transfer) {
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PaymentResponse create(Authentication authentication,
                                  @RequestHeader("Authorization") String authorization,
                                  @RequestBody CreateRequest request) {
        if (request == null) {
            throw new org.springframework.web.server.ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "el cuerpo es obligatorio");
        }
        return toResponse(payments.create(authentication.getName(), authorization,
                request.orderId(), request.method()));
    }

    @GetMapping("/{id}")
    public PaymentResponse get(Authentication authentication, @PathVariable("id") String id) {
        return toResponse(payments.get(authentication.getName(), id));
    }

    @GetMapping("/internal/by-order/{orderId}")
    public PaymentResponse internalByOrder(
            @PathVariable("orderId") String orderId,
            @RequestHeader(name = "X-Internal-Api-Key", required = false) String apiKey) {
        return toResponse(payments.internalByOrder(orderId, apiKey));
    }

    @GetMapping("/internal/split/{paymentId}")
    public List<SplitLineResponse> internalSplit(
            @PathVariable("paymentId") String paymentId,
            @RequestHeader(name = "X-Internal-Api-Key", required = false) String apiKey) {
        return payments.splitByPayment(paymentId, apiKey).stream()
                .map(SplitLineResponse::new)
                .toList();
    }

    public record SplitLineResponse(String subOrderId, String sellerId, String category,
                                    String commissionSource, BigDecimal subtotalArs,
                                    BigDecimal commissionRate, BigDecimal commissionArs,
                                    BigDecimal sellerAmountArs, String mpUserId,
                                    boolean splitApplied, String reason) {
        SplitLineResponse(PaymentSplitLine line) {
            this(line.getSubOrderId(), line.getSellerId(), line.getCategory(),
                    line.getCommissionSource(), line.getSubtotalArs(), line.getCommissionRate(),
                    line.getCommissionArs(), line.getSellerAmountArs(), line.getMpUserId(),
                    line.isSplitApplied(), line.getReason());
        }
    }

    @PostMapping("/webhooks/mercadopago")
    public WebhookResponse webhook(
            @RequestHeader(name = "x-signature", required = false) String signature,
            @RequestHeader(name = "x-request-id", required = false) String requestId,
            @RequestBody WebhookRequest request) {
        boolean processed = webhooks.process(request, signature, requestId);
        return new WebhookResponse(processed ? "PROCESSED" : "IGNORED");
    }

    PaymentResponse toResponse(Payment payment) {
        TransferResponse transfer = payment.getMethod() == PaymentMethod.TRANSFER
                ? new TransferResponse(payment.getTransferAlias(), payment.getTransferCbu(),
                        payment.getTransferHolder())
                : null;
        return new PaymentResponse(payment.getId(), payment.getOrderId(), payment.getMethod().name(),
                payment.getStatus().name(), payment.getAmountArs(), payment.getCreatedAt(),
                payment.getExpiresAt(), payment.getProviderReference(), payment.getInitPoint(), transfer);
    }
}
