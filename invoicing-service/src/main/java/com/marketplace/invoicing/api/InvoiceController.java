package com.marketplace.invoicing.api;

import com.marketplace.invoicing.model.Invoice;
import com.marketplace.invoicing.model.InvoiceLine;
import com.marketplace.invoicing.service.InvoicePdfService;
import com.marketplace.invoicing.service.InvoiceService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/api/v1/invoices")
public class InvoiceController {

    private final InvoiceService invoices;
    private final InvoicePdfService pdfs;

    public InvoiceController(InvoiceService invoices, InvoicePdfService pdfs) {
        this.invoices = invoices;
        this.pdfs = pdfs;
    }

    public record IssueRequest(String orderId, String paymentId) {
    }

    public record InvoiceLineResponse(String description, int quantity, BigDecimal unitPriceArs,
                                      BigDecimal subtotalArs) {
    }

    public record InvoiceResponse(String id, String type, String status, String number,
                                  String pointOfSale, String cae, Instant caeExpiresAt,
                                  Instant issuedAt, String currency, BigDecimal totalArs,
                                  BigDecimal commissionRate, String orderId, String paymentId,
                                  String subOrderId, String sellerId, String sellerEmail,
                                  String sellerLegalName, String sellerCuit, String buyerEmail,
                                  List<InvoiceLineResponse> lines) {
    }

    public record IssueResponse(boolean created, List<InvoiceResponse> invoices) {
    }

    public record InvoicePageResponse(List<InvoiceResponse> items, long total, int page, int size) {
    }

    @PostMapping("/internal/issue")
    public IssueResponse issue(
            @RequestHeader(name = "X-Internal-Api-Key", required = false) String apiKey,
            @RequestBody IssueRequest request) {
        InvoiceService.IssueResult result = invoices.issue(request.orderId(), request.paymentId(),
                apiKey);
        return new IssueResponse(result.created(),
                result.invoices().stream().map(this::toResponse).toList());
    }

    @GetMapping("/orders/{orderId}")
    public List<InvoiceResponse> byOrder(Authentication authentication,
                                         @PathVariable("orderId") String orderId) {
        return invoices.buyerInvoices(authentication.getName(), orderId).stream()
                .map(this::toResponse)
                .toList();
    }

    @GetMapping("/internal/report")
    public List<InvoiceResponse> report(
            @RequestParam(name = "from") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(name = "to") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(name = "type", required = false) String type,
            @RequestHeader(name = "X-Internal-Api-Key", required = false) String apiKey) {
        return invoices.report(from, to, type, apiKey).stream()
                .map(this::toResponse)
                .toList();
    }

    @GetMapping("/me")
    public InvoicePageResponse mine(
            Authentication authentication,
            @RequestHeader("Authorization") String authorization,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "20") int size) {
        InvoiceService.InvoicePage result = invoices.sellerInvoices(authorization, page, size);
        return new InvoicePageResponse(result.items().stream().map(this::toResponse).toList(),
                result.total(), result.page(), result.size());
    }

    @GetMapping("/{id}")
    public InvoiceResponse detail(Authentication authentication, @PathVariable("id") String id) {
        return toResponse(invoices.get(authentication.getName(), id));
    }

    @GetMapping("/{id}/pdf")
    public ResponseEntity<byte[]> pdf(Authentication authentication, @PathVariable("id") String id) {
        Invoice invoice = invoices.get(authentication.getName(), id);
        byte[] pdf = pdfs.pdf(invoice);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setContentDisposition(ContentDisposition.attachment()
                .filename("factura-" + invoice.getNumber() + ".pdf")
                .build());
        return new ResponseEntity<>(pdf, headers, HttpStatus.OK);
    }

    private InvoiceResponse toResponse(Invoice invoice) {
        List<InvoiceLineResponse> lines = invoice.getLines().stream()
                .map(this::toResponse)
                .toList();
        return new InvoiceResponse(invoice.getId(), invoice.getType().name(),
                invoice.getStatus().name(), invoice.getNumber(), invoice.getPointOfSale(),
                invoice.getCae(), invoice.getCaeExpiresAt(), invoice.getIssuedAt(),
                invoice.getCurrency(), invoice.getTotalArs(), invoice.getCommissionRate(),
                invoice.getOrderId(), invoice.getPaymentId(), invoice.getSubOrderId(),
                invoice.getSellerId(), invoice.getSellerEmail(), invoice.getSellerLegalName(),
                invoice.getSellerCuit(), invoice.getBuyerEmail(), lines);
    }

    private InvoiceLineResponse toResponse(InvoiceLine line) {
        return new InvoiceLineResponse(line.getDescription(), line.getQuantity(),
                line.getUnitPriceArs(), line.getSubtotalArs());
    }
}
