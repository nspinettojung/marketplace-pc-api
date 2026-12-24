package com.marketplace.payment.api;

import com.marketplace.payment.service.RefundService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/payments/internal/refunds")
public class RefundController {

    private final RefundService refunds;

    public RefundController(RefundService refunds) {
        this.refunds = refunds;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RefundService.RefundResponse create(
            @RequestHeader(name = "X-Internal-Api-Key", required = false) String apiKey,
            @RequestBody RefundService.CreateRefundRequest request) {
        return refunds.create(apiKey, request);
    }

    @GetMapping("/{id}")
    public RefundService.RefundResponse detail(
            @RequestHeader(name = "X-Internal-Api-Key", required = false) String apiKey,
            @PathVariable("id") String id) {
        return refunds.detail(apiKey, id);
    }

    @PostMapping("/{id}/retry")
    public RefundService.RefundResponse retry(
            @RequestHeader(name = "X-Internal-Api-Key", required = false) String apiKey,
            @PathVariable("id") String id) {
        return refunds.retry(apiKey, id);
    }

    @GetMapping("/payment/{paymentId}")
    public RefundService.RefundListResponse byPayment(
            @RequestHeader(name = "X-Internal-Api-Key", required = false) String apiKey,
            @PathVariable("paymentId") String paymentId) {
        return refunds.byPayment(apiKey, paymentId);
    }

    @PostMapping("/retry")
    public void retryPending(
            @RequestHeader(name = "X-Internal-Api-Key", required = false) String apiKey) {
        refunds.retryPending(apiKey);
    }
}
