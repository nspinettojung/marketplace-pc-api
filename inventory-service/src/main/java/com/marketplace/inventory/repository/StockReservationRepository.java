package com.marketplace.inventory.repository;

import com.marketplace.inventory.model.ReservationStatus;
import com.marketplace.inventory.model.StockReservation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;

public interface StockReservationRepository extends JpaRepository<StockReservation, String> {

    List<StockReservation> findByStatusAndExpiresAtLessThanEqual(ReservationStatus status, Instant instant);

    List<StockReservation> findByStatus(ReservationStatus status);
}
