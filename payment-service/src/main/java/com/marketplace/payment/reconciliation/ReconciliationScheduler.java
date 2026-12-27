package com.marketplace.payment.reconciliation;

import com.marketplace.payment.service.ReconciliationService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class ReconciliationScheduler {

    private final ReconciliationService reconciliations;

    public ReconciliationScheduler(ReconciliationService reconciliations) {
        this.reconciliations = reconciliations;
    }

    @Scheduled(cron = "${reconciliation.cron:0 0 3 * * *}",
            zone = "${reconciliation.timezone:America/Argentina/Buenos_Aires}")
    public void reconcileYesterday() {
        reconciliations.scheduledRun();
    }
}
