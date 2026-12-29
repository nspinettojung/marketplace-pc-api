package com.marketplace.catalog.repository;

import com.marketplace.catalog.model.Product;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.List;

public interface ProductRepository extends JpaRepository<Product, String>, JpaSpecificationExecutor<Product> {

    /**
     * Carga ofertas y especificaciones junto con cada producto para evitar el
     * N+1 en las consultas sin paginación.
     */
    @Override
    @EntityGraph(attributePaths = {"offers", "specifications"})
    List<Product> findAll();
}
