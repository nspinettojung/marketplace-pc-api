package com.marketplace.review.repository;

import com.marketplace.review.model.Review;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface ReviewRepository extends JpaRepository<Review, String> {

    Page<Review> findByProductIdOrderByCreatedAtDesc(String productId, Pageable pageable);

    Page<Review> findByBuyerEmailOrderByCreatedAtDesc(String buyerEmail, Pageable pageable);

    Optional<Review> findByBuyerEmailAndProductId(String buyerEmail, String productId);

    @Query("select avg(r.rating) from Review r where r.productId = :productId")
    Double averageRating(@Param("productId") String productId);
}
