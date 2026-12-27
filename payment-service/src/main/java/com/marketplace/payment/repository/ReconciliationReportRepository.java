package com.marketplace.payment.repository;

import com.marketplace.payment.model.ReconciliationReport;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface ReconciliationReportRepository extends JpaRepository<ReconciliationReport, String> {

    Optional<ReconciliationReport> findByReportDate(LocalDate reportDate);

    List<ReconciliationReport> findAllByOrderByReportDateDesc();
}
