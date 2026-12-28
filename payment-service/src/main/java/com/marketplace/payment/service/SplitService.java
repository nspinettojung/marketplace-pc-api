package com.marketplace.payment.service;

import com.marketplace.payment.gateway.MercadoPagoGateway.SplitLine;
import com.marketplace.payment.model.PaymentSplitLine;
import com.marketplace.payment.order.OrderSnapshot;
import com.marketplace.payment.seller.SellerClient;
import com.marketplace.payment.seller.SplitProfile;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Calcula el split por suborden usando la comisión resuelta por seller-service
 * (vendedor &gt; categoría &gt; global) y las cuentas vinculadas a Mercado Pago.
 */
@Service
public class SplitService {

    private final SellerClient sellers;
    private final String unlinkedPolicy;

    public SplitService(SellerClient sellers,
                        @Value("${mercadopago.unlinked-policy:BLOCK}") String unlinkedPolicy) {
        this.sellers = sellers;
        this.unlinkedPolicy = unlinkedPolicy.trim().toUpperCase(Locale.ROOT);
        if (!this.unlinkedPolicy.equals("BLOCK") && !this.unlinkedPolicy.equals("ALLOW")) {
            throw new IllegalArgumentException(
                    "mercadopago.unlinked-policy debe ser BLOCK o ALLOW");
        }
    }

    public record Line(String subOrderId, String sellerId, String category, String commissionSource,
                       BigDecimal subtotalArs, BigDecimal commissionRate, BigDecimal commissionArs,
                       BigDecimal sellerAmountArs, String mpUserId, boolean splitApplied,
                       String reason) {
    }

    public record SplitResult(List<Line> lines, BigDecimal totalCommissionArs,
                              boolean splitApplied, String reason) {

        public List<SplitLine> gatewayLines() {
            if (lines.isEmpty() || lines.stream().anyMatch(line -> line.mpUserId() == null)) {
                return List.of();
            }
            return lines.stream()
                    .map(line -> new SplitLine(line.subOrderId(), line.sellerId(), line.mpUserId(),
                            line.subtotalArs(), line.commissionArs(), line.sellerAmountArs()))
                    .toList();
        }
    }

    public SplitResult calculate(OrderSnapshot order) {
        List<OrderSnapshot.SubOrder> subOrders = order.subOrders() == null
                ? List.of() : order.subOrders();
        if (subOrders.isEmpty()) {
            return new SplitResult(List.of(), money(BigDecimal.ZERO), true, null);
        }

        List<String> unlinked = new ArrayList<>();
        List<Line> lines = new ArrayList<>();
        BigDecimal totalCommission = BigDecimal.ZERO.setScale(2);
        for (OrderSnapshot.SubOrder subOrder : subOrders) {
            SplitProfile profile = sellers.byId(subOrder.sellerId(), categoryOf(subOrder));
            if (profile == null) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                        "vendedor no encontrado: " + subOrder.sellerId());
            }
            BigDecimal rate = profile.commissionRate();
            if (rate == null) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                        "comisión no disponible para el vendedor: " + subOrder.sellerId());
            }
            BigDecimal subtotal = money(subOrder.subtotalArs());
            BigDecimal commission = subtotal.multiply(rate).setScale(2, RoundingMode.HALF_UP);
            BigDecimal sellerAmount = subtotal.subtract(commission).setScale(2, RoundingMode.HALF_UP);
            totalCommission = totalCommission.add(commission);
            boolean hasMpUser = profile.mpUserId() != null && !profile.mpUserId().isBlank();
            if (!hasMpUser) {
                unlinked.add(subOrder.sellerId());
            }
            lines.add(new Line(subOrder.id(), subOrder.sellerId(), categoryOf(subOrder),
                    profile.source() == null ? "GLOBAL" : profile.source(), subtotal,
                    rate.setScale(4, RoundingMode.HALF_UP), commission, sellerAmount,
                    hasMpUser ? profile.mpUserId() : null, hasMpUser,
                    hasMpUser ? "LINKED" : "UNLINKED"));
        }

        boolean splitApplied = unlinked.isEmpty() || unlinkedPolicy.equals("ALLOW");
        String reason = unlinked.isEmpty() ? null
                : (splitApplied ? "vendedores sin vincular, split omitido: "
                        + String.join(", ", unlinked)
                        : "vendedores sin vincular a Mercado Pago: "
                        + String.join(", ", unlinked));
        if (!splitApplied) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, reason);
        }
        return new SplitResult(lines, totalCommission.setScale(2, RoundingMode.HALF_UP),
                splitApplied, reason);
    }

    public List<PaymentSplitLine> persist(String paymentId, SplitResult split) {
        boolean applied = !split.gatewayLines().isEmpty();
        List<PaymentSplitLine> persisted = new ArrayList<>();
        for (Line line : split.lines()) {
            persisted.add(new PaymentSplitLine(UUID.randomUUID().toString(), paymentId,
                    line.subOrderId(), line.sellerId(), line.category(), line.commissionSource(),
                    line.subtotalArs(), line.commissionRate(), line.commissionArs(),
                    line.sellerAmountArs(), line.mpUserId(), applied,
                    split.reason() == null ? line.reason() : split.reason()));
        }
        return persisted;
    }

    private String categoryOf(OrderSnapshot.SubOrder subOrder) {
        if (subOrder.category() != null && !subOrder.category().isBlank()) {
            return subOrder.category().trim().toUpperCase(Locale.ROOT);
        }
        return "OTROS";
    }

    private BigDecimal money(BigDecimal amount) {
        return amount == null ? BigDecimal.ZERO.setScale(2)
                : amount.setScale(2, RoundingMode.HALF_UP);
    }
}
