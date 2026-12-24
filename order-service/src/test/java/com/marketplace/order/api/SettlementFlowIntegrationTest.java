package com.marketplace.order.api;

import com.marketplace.order.model.Order;
import com.marketplace.order.model.OrderItem;
import com.marketplace.order.model.OrderStatus;
import com.marketplace.order.model.SubOrder;
import com.marketplace.order.repository.OrderRepository;
import com.marketplace.order.settlement.SettlementService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SettlementFlowIntegrationTest {

    @LocalServerPort int port;
    @Value("${internal.api-key}") String internalApiKey;
    @Autowired OrderRepository orders;

    RestClient http;

    @BeforeEach
    void setUp() {
        http = RestClient.builder().baseUrl("http://localhost:" + port).build();
        orders.deleteAll();
    }

    @Test
    void computesEligibilityPerSubOrderWithHoldingPeriodAndExcludesReturns() {
        Instant now = Instant.now();
        Instant oldDelivery = now.minus(Duration.ofDays(20));
        Instant recentDelivery = now.minus(Duration.ofDays(2));
        Instant boundaryDelivery = now.minus(Duration.ofDays(15)).minusMillis(500);
        Instant oldOrder = now.minus(Duration.ofDays(25));

        saveOrder("order-1", "ana@example.com", oldOrder,
                subOrder("sub-1", "seller-1", OrderStatus.DELIVERED, "60000", oldDelivery),
                subOrder("sub-2", "seller-2", OrderStatus.DELIVERED, "40000", recentDelivery));
        saveOrder("order-2", "ana@example.com", oldOrder,
                subOrder("sub-3", "seller-1", OrderStatus.REFUNDED, "50000", oldDelivery),
                subOrder("sub-4", "seller-1", OrderStatus.RETURN_REQUESTED, "30000", oldDelivery),
                subOrder("sub-5", "seller-1", OrderStatus.REFUND_PENDING, "20000", oldDelivery));
        saveOrder("order-3", "ana@example.com", oldOrder,
                subOrder("sub-6", "seller-2", OrderStatus.PAID, "10000", null));
        saveOrder("order-4", "ana@example.com", now.minus(Duration.ofDays(16)),
                subOrder("sub-7", "seller-2", OrderStatus.DELIVERED, "15000", boundaryDelivery));

        SettlementService.SettlementResponse response = settlement(null, null, internalApiKey);

        assertEquals(15, response.holdingDays());
        assertEquals(7, response.items().size());
        assertEquals(0, response.eligibleTotalArs().compareTo(new BigDecimal("75000.00")));
        assertSubOrder(response, "sub-1", true, "60000.00", oldDelivery.plus(Duration.ofDays(15)));
        assertSubOrder(response, "sub-2", false, "0.00", recentDelivery.plus(Duration.ofDays(15)));
        assertSubOrder(response, "sub-3", false, "0.00", oldDelivery.plus(Duration.ofDays(15)));
        assertSubOrder(response, "sub-4", false, "0.00", oldDelivery.plus(Duration.ofDays(15)));
        assertSubOrder(response, "sub-5", false, "0.00", oldDelivery.plus(Duration.ofDays(15)));
        assertSubOrder(response, "sub-6", false, "0.00", null);
        assertSubOrder(response, "sub-7", true, "15000.00",
                boundaryDelivery.plus(Duration.ofDays(15)));
    }

    @Test
    void filtersByCreationRangeAndProtectsInternalEndpoint() {
        Instant now = Instant.now();
        Instant from = now.minus(Duration.ofDays(30));
        Instant to = now.minus(Duration.ofDays(20));
        saveOrder("order-in", "ana@example.com", from.plusSeconds(60),
                subOrder("sub-in", "seller-1", OrderStatus.DELIVERED, "45000",
                        from.minus(Duration.ofDays(10))));
        saveOrder("order-out", "ana@example.com", now.minusSeconds(60),
                subOrder("sub-out", "seller-1", OrderStatus.DELIVERED, "99000",
                        now.minus(Duration.ofDays(20))));

        SettlementService.SettlementResponse response = settlement(from, to, internalApiKey);

        assertEquals(1, response.items().size());
        assertEquals("sub-in", response.items().get(0).subOrderId());
        assertEquals("order-in", response.items().get(0).orderId());
        assertEquals("seller-1", response.items().get(0).sellerId());
        assertTrue(response.items().get(0).eligible());
        assertEquals(0, response.eligibleTotalArs().compareTo(new BigDecimal("45000.00")));

        assertEquals(401, rawSettlement(null, null, null).status());
        assertEquals(401, rawSettlement(null, null, "otra-clave-invalida-1234567890123").status());
        String sameLengthDifferent = internalApiKey.substring(0, internalApiKey.length() - 1) + "X";
        assertEquals(401, rawSettlement(null, null, sameLengthDifferent).status());
        assertEquals(400, rawSettlement(to.toString(), from.toString(), internalApiKey).status());
    }

    private void assertSubOrder(SettlementService.SettlementResponse response, String id,
                                boolean eligible, String amount, Instant eligibleAt) {
        SettlementService.SubOrderSettlement item = response.items().stream()
                .filter(candidate -> candidate.subOrderId().equals(id))
                .findFirst()
                .orElseThrow();
        assertEquals(eligible, item.eligible(), id);
        assertEquals(0, new BigDecimal(amount).compareTo(item.amountToSettleArs()), id);
        if (eligibleAt == null) {
            assertEquals(null, item.eligibleAt(), id);
        } else {
            assertTrue(Math.abs(Duration.between(eligibleAt, item.eligibleAt()).toNanos())
                    < 1_000_000, id + " eligibleAt");
        }
        if (eligible) {
            assertEquals(0, item.subtotalArs().compareTo(item.amountToSettleArs()), id);
        } else {
            assertTrue(item.amountToSettleArs().compareTo(BigDecimal.ZERO) == 0, id);
        }
    }

    private void saveOrder(String id, String buyerEmail, Instant createdAt, SubOrder... subOrders) {
        Order order = new Order(id, buyerEmail, createdAt, OrderStatus.PAID);
        for (SubOrder subOrder : subOrders) {
            order.addSubOrder(subOrder);
        }
        orders.save(order);
    }

    private SubOrder subOrder(String id, String sellerId, OrderStatus status, String amount,
                              Instant deliveredAt) {
        SubOrder subOrder = new SubOrder(id, sellerId, OrderStatus.PENDING_PAYMENT,
                List.of(new OrderItem("offer-" + id, "product-" + id, "Componente",
                        new BigDecimal(amount), 1)));
        if (status == OrderStatus.DELIVERED) {
            subOrder.markDelivered(deliveredAt);
        } else {
            switch (status) {
                case PAID -> subOrder.markPaid();
                case RETURN_REQUESTED -> {
                    subOrder.markDelivered(deliveredAt);
                    subOrder.markReturnRequested();
                }
                case REFUND_PENDING -> {
                    subOrder.markDelivered(deliveredAt);
                    subOrder.markRefundPending();
                }
                case REFUNDED -> {
                    subOrder.markDelivered(deliveredAt);
                    subOrder.markRefunded();
                }
                default -> throw new IllegalArgumentException(status.name());
            }
        }
        return subOrder;
    }

    private SettlementService.SettlementResponse settlement(Instant from, Instant to, String key) {
        return http.get()
                .uri(uri -> {
                    var builder = uri.path("/api/v1/orders/internal/settlement");
                    if (from != null) {
                        builder.queryParam("from", from.toString());
                    }
                    if (to != null) {
                        builder.queryParam("to", to.toString());
                    }
                    return builder.build();
                })
                .header("X-Internal-Api-Key", key)
                .retrieve()
                .body(SettlementService.SettlementResponse.class);
    }

    private RawResponse rawSettlement(String from, String to, String key) {
        var spec = http.get().uri(uri -> {
            var builder = uri.path("/api/v1/orders/internal/settlement");
            if (from != null) {
                builder.queryParam("from", from);
            }
            if (to != null) {
                builder.queryParam("to", to);
            }
            return builder.build();
        });
        if (key != null) {
            spec = spec.header("X-Internal-Api-Key", key);
        }
        return spec.exchange((request, response) -> new RawResponse(response.getStatusCode().value(),
                new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8)));
    }

    record RawResponse(int status, String body) {
    }
}
