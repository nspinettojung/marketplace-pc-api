package com.marketplace.payment.repository;

import com.marketplace.payment.model.Payment;
import com.marketplace.payment.model.PaymentMethod;
import com.marketplace.payment.model.PaymentStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface PaymentRepository extends JpaRepository<Payment, String> {

    boolean existsByOrderIdAndStatus(String orderId, PaymentStatus status);

    Optional<Payment> findFirstByOrderIdAndMethodAndStatus(String orderId, PaymentMethod method,
                                                          PaymentStatus status);

    Optional<Payment> findFirstByOrderIdAndStatus(String orderId, PaymentStatus status);
}
