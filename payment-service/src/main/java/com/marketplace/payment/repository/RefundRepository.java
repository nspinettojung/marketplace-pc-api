package com.marketplace.payment.repository;

import com.marketplace.payment.model.PaymentMethod;
import com.marketplace.payment.model.Refund;
import com.marketplace.payment.model.RefundStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface RefundRepository extends JpaRepository<Refund, String> {

    List<Refund> findByStatusAndMethodAndResolvedAtBetween(RefundStatus status,
                                                          PaymentMethod method,
                                                          Instant from, Instant to);

    Optional<Refund> findByIdempotencyKey(String idempotencyKey);

    Optional<Refund> findByReturnId(String returnId);

    List<Refund> findByPaymentIdAndStatus(String paymentId, RefundStatus status);

    @Query("select coalesce(sum(r.amountArs), 0) from Refund r "
            + "where r.paymentId = :paymentId and r.status = :status")
    BigDecimal sumByPaymentIdAndStatus(@Param("paymentId") String paymentId,
                                       @Param("status") RefundStatus status);
}
