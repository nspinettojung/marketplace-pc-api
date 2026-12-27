package com.marketplace.payment.gateway;

import com.marketplace.payment.model.Payment;
import com.marketplace.payment.model.PaymentMethod;
import com.marketplace.payment.model.PaymentStatus;
import com.marketplace.payment.model.Refund;
import com.marketplace.payment.model.RefundStatus;
import com.marketplace.payment.repository.PaymentRepository;
import com.marketplace.payment.repository.RefundRepository;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Stub local: refleja los pagos aprobados y reembolsos confirmados de Mercado Pago
 * para permitir la conciliación sin credenciales del proveedor.
 */
public class LocalSandboxMovementsGateway implements MercadoPagoMovementsGateway {

    private final PaymentRepository payments;
    private final RefundRepository refunds;

    public LocalSandboxMovementsGateway(PaymentRepository payments, RefundRepository refunds) {
        this.payments = payments;
        this.refunds = refunds;
    }

    @Override
    public List<Movement> movementsFor(LocalDate date) {
        Instant from = MercadoPagoMovementsGateway.startOfDay(date);
        Instant to = MercadoPagoMovementsGateway.startOfNextDay(date);
        List<Movement> movements = new ArrayList<>();
        for (Payment payment : payments.findByStatusAndMethodAndCreatedAtBetween(
                PaymentStatus.APPROVED, PaymentMethod.MERCADO_PAGO, from, to)) {
            movements.add(new Movement(payment.getId(), PAYMENT,
                    payment.getAmountArs(), payment.getCreatedAt()));
        }
        for (Refund refund : refunds.findByStatusAndMethodAndResolvedAtBetween(
                RefundStatus.REFUNDED, PaymentMethod.MERCADO_PAGO, from, to)) {
            movements.add(new Movement(refund.getId(), REFUND,
                    refund.getAmountArs(), refund.getResolvedAt()));
        }
        return movements;
    }
}
