package com.marketplace.order.repository;

import com.marketplace.order.model.SubOrderStatusHistory;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SubOrderStatusHistoryRepository extends JpaRepository<SubOrderStatusHistory, String> {

    List<SubOrderStatusHistory> findBySubOrderIdOrderByChangedAtAscIdAsc(String subOrderId);

    List<SubOrderStatusHistory> findBySubOrderIdInOrderByChangedAtAscIdAsc(List<String> subOrderIds);
}
