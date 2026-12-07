package com.marketplace.inventory.repository;

import com.marketplace.inventory.model.ReservationStatus;
import com.marketplace.inventory.model.StockReservation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface StockReservationRepository extends JpaRepository<StockReservation, String> {

    List<StockReservation> findByStatus(ReservationStatus status);

    /**
     * Expira solo las reservas que siguen ACTIVE al momento del update, para no
     * pisar una confirmación concurrente.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update StockReservation r set r.status = :expired "
            + "where r.status = :active and r.expiresAt <= :now")
    int expireDue(@Param("expired") ReservationStatus expired,
                  @Param("active") ReservationStatus active,
                  @Param("now") Instant now);
}
