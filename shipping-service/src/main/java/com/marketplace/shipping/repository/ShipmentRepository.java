package com.marketplace.shipping.repository;

import com.marketplace.shipping.model.Shipment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ShipmentRepository extends JpaRepository<Shipment, String> {

    Optional<Shipment> findBySubOrderId(String subOrderId);

    Optional<Shipment> findByTrackingNumber(String trackingNumber);
}
