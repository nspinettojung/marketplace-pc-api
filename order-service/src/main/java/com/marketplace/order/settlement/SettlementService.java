package com.marketplace.order.settlement;

import com.marketplace.order.model.Order;
import com.marketplace.order.model.OrderStatus;
import com.marketplace.order.model.SubOrder;
import com.marketplace.order.repository.OrderRepository;
import com.marketplace.security.InternalApiKeys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Calcula qué subórdenes son elegibles para liquidación al vendedor.
 * Solo cálculo y reporte: no realiza payouts.
 */
@Service
public class SettlementService {

    private final OrderRepository orders;
    private final String internalApiKey;
    private final int holdingDays;
    private final Duration holdingPeriod;

    public record SubOrderSettlement(String subOrderId, String orderId, String sellerId,
                                     String status, BigDecimal subtotalArs, Instant deliveredAt,
                                     Instant eligibleAt, boolean eligible,
                                     BigDecimal amountToSettleArs) {
    }

    public record SettlementResponse(int holdingDays, List<SubOrderSettlement> items,
                                     BigDecimal eligibleTotalArs) {
    }

    public SettlementService(OrderRepository orders,
                             @Value("${internal.api-key}") String internalApiKey,
                             @Value("${settlement.holding-days:15}") int holdingDays) {
        this.orders = orders;
        this.internalApiKey = internalApiKey;
        this.holdingDays = holdingDays;
        this.holdingPeriod = Duration.ofDays(holdingDays);
    }

    public SettlementResponse settlement(Instant from, Instant to, String apiKey) {
        requireInternalKey(apiKey);
        Instant start = from == null ? Instant.EPOCH : from;
        Instant end = to == null ? Instant.now() : to;
        if (start.isAfter(end)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "from no puede ser posterior a to");
        }

        Instant now = Instant.now();
        BigDecimal eligibleTotal = BigDecimal.ZERO.setScale(2);
        List<SubOrderSettlement> items = new ArrayList<>();
        for (Order order : orders.findByCreatedAtBetweenOrderByCreatedAtAsc(start, end)) {
            for (SubOrder subOrder : order.getSubOrders()) {
                Instant deliveredAt = subOrder.getDeliveredAt();
                Instant eligibleAt = deliveredAt == null ? null : deliveredAt.plus(holdingPeriod);
                boolean eligible = subOrder.getStatus() == OrderStatus.DELIVERED
                        && eligibleAt != null && !eligibleAt.isAfter(now);
                BigDecimal amount = eligible
                        ? subOrder.getSubtotalArs().setScale(2, RoundingMode.HALF_UP)
                        : BigDecimal.ZERO.setScale(2);
                if (eligible) {
                    eligibleTotal = eligibleTotal.add(amount);
                }
                items.add(new SubOrderSettlement(subOrder.getId(), order.getId(),
                        subOrder.getSellerId(), subOrder.getStatus().name(),
                        subOrder.getSubtotalArs(), deliveredAt, eligibleAt, eligible, amount));
            }
        }
        return new SettlementResponse(holdingDays, items,
                eligibleTotal.setScale(2, RoundingMode.HALF_UP));
    }

    private void requireInternalKey(String apiKey) {
        if (!InternalApiKeys.matches(apiKey, internalApiKey)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "clave interna inválida");
        }
    }
}
