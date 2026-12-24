package com.marketplace.order.repository;

import com.marketplace.order.model.ReturnRequest;
import com.marketplace.order.model.ReturnStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ReturnRequestRepository extends JpaRepository<ReturnRequest, String> {

    boolean existsBySubOrderIdAndStatus(String subOrderId, ReturnStatus status);

    List<ReturnRequest> findByBuyerEmailOrderByCreatedAtDesc(String buyerEmail);

    List<ReturnRequest> findByStatus(ReturnStatus status);
}
