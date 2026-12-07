package com.marketplace.payment.invoicing;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class InvoiceIssuanceRetryScheduler {

    private final InvoiceIssuanceService issuance;

    public InvoiceIssuanceRetryScheduler(InvoiceIssuanceService issuance) {
        this.issuance = issuance;
    }

    @Scheduled(fixedDelayString = "${invoicing.retry-scan-ms:60000}")
    public void retryPending() {
        issuance.retryPending();
    }
}
