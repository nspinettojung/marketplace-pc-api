package com.marketplace.invoicing.repository;

import com.marketplace.invoicing.model.Invoice;
import com.marketplace.invoicing.model.InvoiceType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;

public interface InvoiceRepository extends JpaRepository<Invoice, String> {

    List<Invoice> findByOrderIdOrderByTypeAscSubOrderIdAsc(String orderId);

    List<Invoice> findByOrderIdAndTypeOrderBySubOrderIdAsc(String orderId, InvoiceType type);

    Page<Invoice> findBySellerIdOrderByIssuedAtDesc(String sellerId, Pageable pageable);

    List<Invoice> findByIssuedAtBetweenOrderByIssuedAtAsc(Instant from, Instant to);

    List<Invoice> findByTypeAndIssuedAtBetweenOrderByIssuedAtAsc(InvoiceType type,
                                                                Instant from, Instant to);
}
