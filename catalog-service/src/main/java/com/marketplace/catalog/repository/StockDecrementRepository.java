package com.marketplace.catalog.repository;

import com.marketplace.catalog.model.StockDecrement;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StockDecrementRepository extends JpaRepository<StockDecrement, String> {
}
