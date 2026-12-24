package com.marketplace.backoffice.report;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@RestController
@RequestMapping("/api/v1/backoffice/reports")
public class ReportController {

    private static final MediaType CSV = MediaType.parseMediaType("text/csv;charset=UTF-8");

    private final ReportService reports;

    public ReportController(ReportService reports) {
        this.reports = reports;
    }

    @GetMapping("/summary")
    public SummaryReport summary(
            @RequestParam(name = "from", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(name = "to", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return reports.summary(from, to);
    }

    @GetMapping("/summary.csv")
    public ResponseEntity<byte[]> summaryCsv(
            @RequestParam(name = "from", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(name = "to", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        SummaryReport report = reports.summary(from, to);
        List<List<String>> rows = new ArrayList<>();
        rows.add(List.of("metrica", "valor"));
        rows.add(List.of("gmv_ars", value(report.gmvArs())));
        rows.add(List.of("ordenes_total", Long.toString(report.ordersTotal())));
        rows.add(List.of("ordenes_pagadas", Long.toString(report.ordersPaid())));
        rows.add(List.of("ordenes_canceladas", Long.toString(report.ordersCancelled())));
        rows.add(List.of("ordenes_pendientes_pago",
                Long.toString(report.ordersPendingPayment())));
        rows.add(List.of("tasa_conversion", value(report.conversionRate())));
        rows.add(List.of("comision_ars", value(report.commissionArs())));
        rows.add(List.of("ticket_promedio_ars", value(report.averageOrderValueArs())));
        rows.add(List.of("a_liquidar", value(report.amountToSettleArs())));
        return csv("resumen.csv", rows);
    }

    @GetMapping("/top-products")
    public List<TopProductReport> topProducts(
            @RequestParam(name = "from", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(name = "to", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(name = "limit", defaultValue = "10") int limit) {
        return reports.topProducts(from, to, limit);
    }

    @GetMapping("/top-products.csv")
    public ResponseEntity<byte[]> topProductsCsv(
            @RequestParam(name = "from", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(name = "to", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(name = "limit", defaultValue = "10") int limit) {
        List<List<String>> rows = new ArrayList<>();
        rows.add(List.of("producto_id", "nombre", "cantidad", "ingresos_ars"));
        for (TopProductReport product : reports.topProducts(from, to, limit)) {
            rows.add(List.of(product.productId(), product.name(),
                    Integer.toString(product.quantity()), value(product.revenueArs())));
        }
        return csv("top-productos.csv", rows);
    }

    @GetMapping("/top-sellers")
    public List<TopSellerReport> topSellers(
            @RequestParam(name = "from", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(name = "to", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(name = "limit", defaultValue = "10") int limit) {
        return reports.topSellers(from, to, limit);
    }

    @GetMapping("/top-sellers.csv")
    public ResponseEntity<byte[]> topSellersCsv(
            @RequestParam(name = "from", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(name = "to", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(name = "limit", defaultValue = "10") int limit) {
        List<List<String>> rows = new ArrayList<>();
        rows.add(List.of("vendedor_id", "razon_social", "ordenes", "ingresos_ars",
                "comision_ars"));
        for (TopSellerReport seller : reports.topSellers(from, to, limit)) {
            rows.add(List.of(seller.sellerId(), seller.legalName(),
                    Integer.toString(seller.orders()), value(seller.revenueArs()),
                    value(seller.commissionArs())));
        }
        return csv("top-vendedores.csv", rows);
    }

    private ResponseEntity<byte[]> csv(String filename, List<List<String>> rows) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(CSV);
        headers.setContentDisposition(ContentDisposition.attachment().filename(filename).build());
        return ResponseEntity.ok().headers(headers)
                .body(CsvSupport.csv(rows).getBytes(StandardCharsets.UTF_8));
    }

    private String value(BigDecimal amount) {
        return amount == null ? "0.00" : amount.toPlainString();
    }
}
