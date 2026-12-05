package com.marketplace.catalog.repository;

import com.marketplace.catalog.model.Product;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ProductRepository extends JpaRepository<Product, String> {

    /**
     * Carga ofertas y especificaciones junto con cada producto para evitar el
     * N+1 al armar el listado del catálogo.
     */
    @Override
    @EntityGraph(attributePaths = {"offers", "specifications"})
    List<Product> findAll();
}
