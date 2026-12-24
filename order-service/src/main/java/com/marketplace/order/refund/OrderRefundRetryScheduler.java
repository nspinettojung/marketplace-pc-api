package com.marketplace.order.refund;

import com.marketplace.order.service.OrderService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class OrderRefundRetryScheduler {

    private final OrderService orders;
    private final String internalApiKey;

    public OrderRefundRetryScheduler(OrderService orders,
                                     @Value("${internal.api-key}") String internalApiKey) {
        this.orders = orders;
        this.internalApiKey = internalApiKey;
    }

    @Scheduled(fixedDelayString = "${refunds.retry-scan-ms:60000}")
    public void retryPending() {
        orders.retryPendingRefunds(internalApiKey);
    }
}
