package com.marketplace.payment.refund;

import com.marketplace.payment.service.RefundService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class RefundRetryScheduler {

    private final RefundService refunds;
    private final String internalApiKey;

    public RefundRetryScheduler(RefundService refunds,
                                @Value("${internal.api-key}") String internalApiKey) {
        this.refunds = refunds;
        this.internalApiKey = internalApiKey;
    }

    @Scheduled(fixedDelayString = "${refunds.retry-scan-ms:60000}")
    public void retryPending() {
        refunds.retryPending(internalApiKey);
    }
}
