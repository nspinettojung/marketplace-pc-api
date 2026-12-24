package com.marketplace.backoffice.report;

import com.marketplace.backoffice.invoice.InvoiceClient;
import com.marketplace.backoffice.invoice.InvoiceSnapshot;
import com.marketplace.backoffice.order.OrderClient;
import com.marketplace.backoffice.order.OrderSnapshot;
import com.marketplace.backoffice.order.OrderSnapshot.ItemSnapshot;
import com.marketplace.backoffice.order.OrderSnapshot.SubOrderSnapshot;
import com.marketplace.backoffice.seller.SellerClient;
import com.marketplace.backoffice.settlement.SettlementClient;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

@Service
public class ReportService {

    private static final ZoneId ART = ZoneId.of("America/Argentina/Buenos_Aires");
    private static final LocalDate EARLIEST = LocalDate.of(1970, 1, 1);
    private static final Set<String> PAID_STATUSES =
            Set.of("PAID", "PREPARING", "SHIPPED", "DELIVERED");
    private static final int MAX_LIMIT = 50;

    private final OrderClient orders;
    private final InvoiceClient invoices;
    private final SellerClient sellers;
    private final SettlementClient settlements;

    public ReportService(OrderClient orders, InvoiceClient invoices, SellerClient sellers,
                         SettlementClient settlements) {
        this.orders = orders;
        this.invoices = invoices;
        this.sellers = sellers;
        this.settlements = settlements;
    }

    public SummaryReport summary(LocalDate from, LocalDate to) {
        Range range = range(from, to);
        List<OrderSnapshot> reportOrders = orders.report(range.from(), range.to());

        long total = reportOrders.size();
        long paid = reportOrders.stream().filter(this::isPaid).count();
        long cancelled = reportOrders.stream()
                .filter(order -> "CANCELLED".equals(order.status()))
                .count();
        long pending = reportOrders.stream()
                .filter(order -> "PENDING_PAYMENT".equals(order.status()))
                .count();
        BigDecimal gmv = money(reportOrders.stream()
                .filter(this::isPaid)
                .map(OrderSnapshot::totalArs)
                .reduce(BigDecimal.ZERO, BigDecimal::add));
        BigDecimal commission = money(invoices.report(range.from(), range.to(), "COMMISSION")
                .stream()
                .map(InvoiceSnapshot::totalArs)
                .reduce(BigDecimal.ZERO, BigDecimal::add));
        BigDecimal conversion = total == 0
                ? BigDecimal.ZERO.setScale(4)
                : BigDecimal.valueOf(paid)
                        .divide(BigDecimal.valueOf(total), 4, RoundingMode.HALF_UP);
        BigDecimal average = paid == 0
                ? BigDecimal.ZERO.setScale(2)
                : gmv.divide(BigDecimal.valueOf(paid), 2, RoundingMode.HALF_UP);
        BigDecimal toSettle = money(settlements.eligibleTotal(range.from(), range.to()));

        return new SummaryReport(gmv, total, paid, cancelled, pending, conversion, commission,
                average, toSettle);
    }

    public List<TopProductReport> topProducts(LocalDate from, LocalDate to, int limit) {
        requireLimit(limit);
        Range range = range(from, to);

        Map<String, ProductAccumulator> products = new HashMap<>();
        for (OrderSnapshot order : orders.report(range.from(), range.to())) {
            if (!isPaid(order)) {
                continue;
            }
            for (SubOrderSnapshot subOrder : order.subOrders()) {
                for (ItemSnapshot item : subOrder.items()) {
                    products.merge(item.productId(),
                            new ProductAccumulator(item.name(), item.quantity(), item.subtotal()),
                            ProductAccumulator::plus);
                }
            }
        }

        return products.entrySet().stream()
                .map(entry -> new TopProductReport(entry.getKey(), entry.getValue().name(),
                        entry.getValue().quantity(), money(entry.getValue().revenue())))
                .sorted(Comparator.comparing(TopProductReport::revenueArs).reversed()
                        .thenComparing(Comparator.comparingInt(TopProductReport::quantity).reversed())
                        .thenComparing(TopProductReport::name,
                                Comparator.nullsLast(String::compareTo)))
                .limit(limit)
                .toList();
    }

    public List<TopSellerReport> topSellers(LocalDate from, LocalDate to, int limit) {
        requireLimit(limit);
        Range range = range(from, to);

        Map<String, SellerAccumulator> totals = new HashMap<>();
        for (OrderSnapshot order : orders.report(range.from(), range.to())) {
            if (!isPaid(order)) {
                continue;
            }
            for (SubOrderSnapshot subOrder : order.subOrders()) {
                totals.merge(subOrder.sellerId(),
                        new SellerAccumulator(1, subOrder.subtotalArs()),
                        SellerAccumulator::plus);
            }
        }
        if (totals.isEmpty()) {
            return List.of();
        }

        Map<String, BigDecimal> commissions = new HashMap<>();
        for (InvoiceSnapshot invoice : invoices.report(range.from(), range.to(), "COMMISSION")) {
            commissions.merge(invoice.sellerId(), invoice.totalArs(), BigDecimal::add);
        }
        Map<String, String> names = new HashMap<>();
        for (var seller : sellers.byIds(totals.keySet())) {
            names.put(seller.id(), seller.legalName());
        }

        return totals.entrySet().stream()
                .map(entry -> new TopSellerReport(entry.getKey(),
                        names.get(entry.getKey()),
                        entry.getValue().orders(),
                        money(entry.getValue().revenue()),
                        money(commissions.getOrDefault(entry.getKey(), BigDecimal.ZERO))))
                .sorted(Comparator.comparing(TopSellerReport::revenueArs).reversed()
                        .thenComparing(Comparator.comparingInt(TopSellerReport::orders).reversed())
                        .thenComparing(TopSellerReport::legalName,
                                Comparator.nullsLast(String::compareTo)))
                .limit(limit)
                .toList();
    }

    private Range range(LocalDate from, LocalDate to) {
        LocalDate startDate = from == null ? EARLIEST : from;
        LocalDate endDate = to == null ? LocalDate.now(ART) : to;
        if (startDate.isAfter(endDate)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "from no puede ser posterior a to");
        }
        Instant start = startDate.atStartOfDay(ART).toInstant();
        Instant end = endDate.atTime(LocalTime.MAX).atZone(ART).toInstant();
        return new Range(start, end);
    }

    private void requireLimit(int limit) {
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "limit debe estar entre 1 y " + MAX_LIMIT);
        }
    }

    private boolean isPaid(OrderSnapshot order) {
        return PAID_STATUSES.contains(order.status());
    }

    private BigDecimal money(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    private record Range(Instant from, Instant to) {
    }

    private record ProductAccumulator(String name, int quantity, BigDecimal revenue) {

        ProductAccumulator plus(ProductAccumulator other) {
            return new ProductAccumulator(
                    Objects.requireNonNullElse(other.name, name),
                    quantity + other.quantity,
                    revenue.add(other.revenue));
        }
    }

    private record SellerAccumulator(int orders, BigDecimal revenue) {

        SellerAccumulator plus(SellerAccumulator other) {
            return new SellerAccumulator(orders + other.orders, revenue.add(other.revenue));
        }
    }
}
