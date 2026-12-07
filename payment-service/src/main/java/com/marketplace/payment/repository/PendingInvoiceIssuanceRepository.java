package com.marketplace.payment.repository;

import com.marketplace.payment.model.PendingInvoiceIssuance;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PendingInvoiceIssuanceRepository extends JpaRepository<PendingInvoiceIssuance, String> {
}
