package com.marketplace.order.repository;

import com.marketplace.order.model.Order;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface OrderRepository extends JpaRepository<Order, String> {

    List<Order> findByBuyerEmailOrderByCreatedAtDesc(String buyerEmail);

    @Query("select distinct o from Order o join o.subOrders s where s.id = :id")
    Optional<Order> findBySubOrderId(@Param("id") String id);
}
