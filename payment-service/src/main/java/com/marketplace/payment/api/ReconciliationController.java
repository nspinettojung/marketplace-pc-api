package com.marketplace.payment.api;

import com.marketplace.payment.service.ReconciliationService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/payments/internal/reconciliation")
public class ReconciliationController {

    private final ReconciliationService reconciliations;

    public ReconciliationController(ReconciliationService reconciliations) {
        this.reconciliations = reconciliations;
    }

    @PostMapping("/run")
    public ReconciliationService.ReconciliationResponse run(
            @RequestHeader(name = "X-Internal-Api-Key", required = false) String apiKey,
            @RequestParam(name = "date", required = false) String date) {
        return reconciliations.run(apiKey, date);
    }

    @GetMapping
    public List<ReconciliationService.ReconciliationResponse> list(
            @RequestHeader(name = "X-Internal-Api-Key", required = false) String apiKey) {
        return reconciliations.list(apiKey);
    }

    @GetMapping("/{date}")
    public ReconciliationService.ReconciliationResponse detail(
            @RequestHeader(name = "X-Internal-Api-Key", required = false) String apiKey,
            @PathVariable("date") String date) {
        return reconciliations.get(apiKey, date);
    }
}
