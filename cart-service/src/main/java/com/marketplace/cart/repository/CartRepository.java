package com.marketplace.cart.repository;

import com.marketplace.cart.model.Cart;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface CartRepository extends JpaRepository<Cart, String> {

    Optional<Cart> findByOwnerEmail(String ownerEmail);
}
