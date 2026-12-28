package com.marketplace.seller.repository;

import com.marketplace.seller.model.SellerConnection;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface SellerConnectionRepository extends JpaRepository<SellerConnection, String> {

    Optional<SellerConnection> findByState(String state);
}
