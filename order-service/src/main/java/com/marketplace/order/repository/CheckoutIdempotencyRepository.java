package com.marketplace.order.repository;

import com.marketplace.order.model.CheckoutIdempotency;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface CheckoutIdempotencyRepository extends JpaRepository<CheckoutIdempotency, String> {

    Optional<CheckoutIdempotency> findByBuyerEmailAndIdempotencyKey(String buyerEmail,
                                                                    String idempotencyKey);
}
