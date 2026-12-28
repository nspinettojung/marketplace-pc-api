package com.marketplace.payment.repository;

import com.marketplace.payment.model.PaymentSplitLine;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PaymentSplitLineRepository extends JpaRepository<PaymentSplitLine, String> {

    List<PaymentSplitLine> findByPaymentIdOrderBySubOrderIdAsc(String paymentId);
}
