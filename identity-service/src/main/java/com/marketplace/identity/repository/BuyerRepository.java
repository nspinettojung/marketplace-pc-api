package com.marketplace.identity.repository;

import com.marketplace.identity.model.Buyer;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface BuyerRepository extends JpaRepository<Buyer, String> {

    Optional<Buyer> findByEmail(String email);
}
