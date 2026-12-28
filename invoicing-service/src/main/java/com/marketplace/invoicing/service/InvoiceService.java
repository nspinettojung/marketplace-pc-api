package com.marketplace.invoicing.service;

import com.marketplace.invoicing.model.Invoice;
import com.marketplace.invoicing.model.InvoiceLine;
import com.marketplace.invoicing.model.InvoiceNumberSequence;
import com.marketplace.invoicing.model.InvoiceType;
import com.marketplace.invoicing.order.OrderClient;
import com.marketplace.invoicing.order.OrderSnapshot;
import com.marketplace.invoicing.repository.InvoiceNumberSequenceRepository;
import com.marketplace.invoicing.repository.InvoiceRepository;
import com.marketplace.invoicing.seller.CommissionProfile;
import com.marketplace.invoicing.seller.SellerClient;
import com.marketplace.invoicing.seller.SellerSnapshot;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class InvoiceService {

    private static final long CAE_VALIDITY_DAYS = 10;
    private static final int MAX_ID_LENGTH = 128;
    private static final Pattern ID_PATTERN = Pattern.compile("[A-Za-z0-9._:-]+");

    private final InvoiceRepository invoices;
    private final InvoiceNumberSequenceRepository sequences;
    private final OrderClient orders;
    private final SellerClient sellers;
    private final String internalApiKey;
    private final BigDecimal commissionRate;

    public InvoiceService(InvoiceRepository invoices, InvoiceNumberSequenceRepository sequences,
                          OrderClient orders, SellerClient sellers,
                          @Value("${internal.api-key}") String internalApiKey,
                          @Value("${invoicing.commission-rate:0.05}") BigDecimal commissionRate) {
        if (commissionRate == null || commissionRate.compareTo(BigDecimal.ZERO) < 0
                || commissionRate.compareTo(BigDecimal.ONE) > 0) {
            throw new IllegalArgumentException(
                    "invoicing.commission-rate debe estar entre 0 y 1");
        }
        this.invoices = invoices;
        this.sequences = sequences;
        this.orders = orders;
        this.sellers = sellers;
        this.internalApiKey = internalApiKey;
        this.commissionRate = commissionRate;
    }

    public record IssueResult(boolean created, List<Invoice> invoices) {
    }

    public record InvoicePage(List<Invoice> items, long total, int page, int size) {
    }

    /**
     * Emite los comprobantes de una orden pagada. Por cada suborden crea la
     * factura de venta del vendedor al comprador y la factura de comisión del
     * marketplace al vendedor. Es idempotente por orden.
     */
    @Transactional
    public synchronized IssueResult issue(String orderId, String paymentId, String apiKey) {
        requireInternalKey(apiKey);
        String normalizedOrderId = requireText(orderId, "orderId es obligatorio");
        String normalizedPaymentId = requireText(paymentId, "paymentId es obligatorio");

        List<Invoice> existing = invoices.findByOrderIdOrderByTypeAscSubOrderIdAsc(normalizedOrderId);
        if (!existing.isEmpty()) {
            return new IssueResult(false, existing);
        }

        OrderSnapshot order = orders.order(normalizedOrderId);
        if (order == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "orden no encontrada");
        }
        if (!"PAID".equals(order.status())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "la orden no está pagada");
        }

        Instant issuedAt = Instant.now();
        Map<String, SellerSnapshot> sellerCache = new HashMap<>();
        Map<String, BigDecimal> commissionCache = new HashMap<>();
        List<Invoice> created = new ArrayList<>();
        for (OrderSnapshot.SubOrderSnapshot subOrder : order.subOrders()) {
            SellerSnapshot seller = sellerCache.computeIfAbsent(subOrder.sellerId(), sellerId -> {
                SellerSnapshot snapshot = sellers.byId(sellerId);
                if (snapshot == null) {
                    throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                            "vendedor no encontrado: " + sellerId);
                }
                return snapshot;
            });
            created.add(saleInvoice(order, subOrder, seller, normalizedPaymentId, issuedAt));
            created.add(commissionInvoice(order, subOrder, seller, normalizedPaymentId, issuedAt,
                    commissionRateFor(subOrder, commissionCache)));
        }
        return new IssueResult(true, invoices.saveAll(created));
    }

    @Transactional(readOnly = true)
    public List<Invoice> buyerInvoices(String buyerEmail, String orderId) {
        OrderSnapshot order = requireOwnedOrder(buyerEmail, orderId);
        return invoices.findByOrderIdAndTypeOrderBySubOrderIdAsc(order.id(), InvoiceType.SALE);
    }

    @Transactional(readOnly = true)
    public InvoicePage sellerInvoices(String authorization, int page, int size) {
        validatePagination(page, size);
        SellerSnapshot seller = sellers.me(authorization);
        if (seller == null) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "el usuario no es un vendedor registrado");
        }
        Page<Invoice> result = invoices.findBySellerIdOrderByIssuedAtDesc(seller.id(),
                PageRequest.of(page, size));
        return new InvoicePage(result.getContent(), result.getTotalElements(), page, size);
    }

    /**
     * Comprobantes emitidos dentro de un rango para los reportes del backoffice.
     * El tipo es opcional (SALE o COMMISSION).
     */
    @Transactional(readOnly = true)
    public List<Invoice> report(Instant from, Instant to, String type, String apiKey) {
        requireInternalKey(apiKey);
        if (from == null || to == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "from y to son obligatorios");
        }
        if (from.isAfter(to)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "from no puede ser posterior a to");
        }
        if (type == null || type.isBlank()) {
            return invoices.findByIssuedAtBetweenOrderByIssuedAtAsc(from, to);
        }
        InvoiceType parsed;
        try {
            parsed = InvoiceType.valueOf(type.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "type inválido: " + type);
        }
        return invoices.findByTypeAndIssuedAtBetweenOrderByIssuedAtAsc(parsed, from, to);
    }

    @Transactional(readOnly = true)
    public Invoice get(String requesterEmail, String invoiceId) {
        requireId(invoiceId, "invoiceId");
        Invoice invoice = invoices.findById(invoiceId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "factura no encontrada"));
        if (canRead(invoice, requesterEmail)) {
            return invoice;
        }
        throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                "la factura pertenece a otro usuario");
    }

    private boolean canRead(Invoice invoice, String requesterEmail) {
        if (invoice.getType() == InvoiceType.SALE
                && invoice.getBuyerEmail().equals(requesterEmail)) {
            return true;
        }
        return invoice.getSellerEmail() != null
                && invoice.getSellerEmail().equals(requesterEmail);
    }

    private OrderSnapshot requireOwnedOrder(String buyerEmail, String orderId) {
        String normalizedOrderId = requireText(orderId, "orderId es obligatorio");
        OrderSnapshot order = orders.order(normalizedOrderId);
        if (order == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "orden no encontrada");
        }
        if (!order.buyerEmail().equals(buyerEmail)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "la orden pertenece a otro comprador");
        }
        return order;
    }

    private Invoice saleInvoice(OrderSnapshot order, OrderSnapshot.SubOrderSnapshot subOrder,
                                SellerSnapshot seller, String paymentId, Instant issuedAt) {
        List<InvoiceLine> lines = subOrder.items().stream()
                .map(item -> new InvoiceLine(item.name(), item.quantity(), item.unitPriceArs(),
                        item.subtotal()))
                .toList();
        return new Invoice(UUID.randomUUID().toString(), InvoiceType.SALE,
                nextNumber(InvoiceType.SALE), "0001", simulatedCae(), caeExpiry(issuedAt), issuedAt,
                subOrder.subtotalArs(), null, order.id(), paymentId, subOrder.id(), seller.id(),
                seller.email(), seller.legalName(), seller.cuit(), order.buyerEmail(), lines);
    }

    private Invoice commissionInvoice(OrderSnapshot order, OrderSnapshot.SubOrderSnapshot subOrder,
                                      SellerSnapshot seller, String paymentId, Instant issuedAt,
                                      BigDecimal rate) {
        BigDecimal amount = subOrder.subtotalArs().multiply(rate)
                .setScale(2, RoundingMode.HALF_UP);
        String description = "Comisión marketplace " + percent(rate)
                + " sobre suborden " + subOrder.id();
        List<InvoiceLine> lines = List.of(new InvoiceLine(description, 1, amount, amount));
        return new Invoice(UUID.randomUUID().toString(), InvoiceType.COMMISSION,
                nextNumber(InvoiceType.COMMISSION), "0002", simulatedCae(), caeExpiry(issuedAt),
                issuedAt, amount, rate, order.id(), paymentId, subOrder.id(), seller.id(),
                seller.email(), seller.legalName(), seller.cuit(), order.buyerEmail(), lines);
    }

    private BigDecimal commissionRateFor(OrderSnapshot.SubOrderSnapshot subOrder,
                                         Map<String, BigDecimal> cache) {
        String key = subOrder.sellerId() + "|"
                + (subOrder.category() == null ? "" : subOrder.category());
        return cache.computeIfAbsent(key, ignored -> {
            CommissionProfile profile = sellers.commission(subOrder.sellerId(), subOrder.category());
            if (profile == null || profile.commissionRate() == null
                    || profile.commissionRate().compareTo(BigDecimal.ZERO) < 0
                    || profile.commissionRate().compareTo(BigDecimal.ONE) > 0) {
                return commissionRate;
            }
            return profile.commissionRate().setScale(4, RoundingMode.HALF_UP);
        });
    }

    private String nextNumber(InvoiceType type) {
        String pointOfSale = type == InvoiceType.SALE ? "0001" : "0002";
        InvoiceNumberSequence sequence = sequences.lockByType(type.name())
                .orElseGet(() -> sequences.save(new InvoiceNumberSequence(type.name(), 0)));
        long value = sequence.next();
        sequences.save(sequence);
        return "A-" + pointOfSale + "-" + String.format("%08d", value);
    }

    private Instant caeExpiry(Instant issuedAt) {
        return issuedAt.plus(CAE_VALIDITY_DAYS, ChronoUnit.DAYS);
    }

    private String simulatedCae() {
        long value = Math.floorMod(UUID.randomUUID().getMostSignificantBits(),
                100_000_000_000_000L);
        return String.format("%014d", value);
    }

    private String percent(BigDecimal rate) {
        return rate.multiply(BigDecimal.valueOf(100))
                .stripTrailingZeros()
                .toPlainString() + "%";
    }

    private void validatePagination(int page, int size) {
        if (page < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "page debe ser mayor o igual a 0");
        }
        if (size < 1 || size > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "size debe estar entre 1 y 100");
        }
    }

    private String requireText(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
        }
        String trimmed = value.trim();
        if (!trimmed.equals(value) || trimmed.length() > MAX_ID_LENGTH
                || !ID_PATTERN.matcher(trimmed).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message.replace(
                    "es obligatorio", "inválido"));
        }
        return trimmed;
    }

    private void requireId(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, field + " es obligatorio");
        }
        String trimmed = value.trim();
        if (!trimmed.equals(value) || trimmed.length() > MAX_ID_LENGTH
                || !ID_PATTERN.matcher(trimmed).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, field + " inválido");
        }
    }

    private void requireInternalKey(String apiKey) {
        if (!keyMatches(apiKey)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "clave interna inválida");
        }
    }

    private boolean keyMatches(String apiKey) {
        if (apiKey == null || internalApiKey == null) {
            return false;
        }
        return MessageDigest.isEqual(apiKey.getBytes(StandardCharsets.UTF_8),
                internalApiKey.getBytes(StandardCharsets.UTF_8));
    }
}
