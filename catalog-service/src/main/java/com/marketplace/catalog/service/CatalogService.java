package com.marketplace.catalog.service;

import com.marketplace.catalog.domain.Offer;
import com.marketplace.catalog.model.Product;
import com.marketplace.catalog.model.StockDecrement;
import com.marketplace.catalog.repository.ProductRepository;
import com.marketplace.catalog.repository.StockDecrementRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class CatalogService {

    private static final int MAX_ID_LENGTH = 128;
    private static final Pattern ID_PATTERN = Pattern.compile("[A-Za-z0-9._:-]+");
    private static final int MAX_QUANTITY = 999;
    private static final int MAX_STOCK = 1_000_000;
    private static final int MAX_BATCH_ITEMS = 100;
    private static final BigDecimal MAX_PRICE = new BigDecimal("999999999");

    public record ComponentSummary(String id, String name, String category,
                                   Map<String, String> specifications,
                                   boolean hasAvailableOffers, BigDecimal cheapestPriceArs) {
    }

    public record CatalogPage(List<ComponentSummary> items, long total) {
    }

    public record OfferDetail(String id, String sellerId, BigDecimal priceArs, int stock) {
    }

    public record ComponentDetail(String id, String name, String category,
                                  Map<String, String> specifications, List<OfferDetail> offers) {
    }

    public record OfferSnapshot(String offerId, String productId, String name, String sellerId,
                                BigDecimal priceArs, int stock, boolean available) {
    }

    public record StockDecrementItem(String offerId, int quantity) {
    }

    private final ProductRepository products;
    private final StockDecrementRepository decrements;
    private final String internalApiKey;

    public CatalogService(ProductRepository products, StockDecrementRepository decrements,
                          @Value("${internal.api-key}") String internalApiKey) {
        this.products = products;
        this.decrements = decrements;
        this.internalApiKey = internalApiKey;
    }

    public CatalogPage list(int page, int size, Map<String, String> filters, String query,
                            BigDecimal minPrice, BigDecimal maxPrice) {
        List<ComponentSummary> all = products.findAll().stream()
                .map(this::toSummary)
                .filter(summary -> matches(summary, filters))
                .filter(summary -> matchesName(summary, query))
                .filter(summary -> matchesPrice(summary, minPrice, maxPrice))
                .sorted(Comparator.comparing(ComponentSummary::cheapestPriceArs,
                        Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(ComponentSummary::id))
                .toList();
        List<ComponentSummary> items = all.stream()
                .skip((long) page * size)
                .limit(size)
                .toList();
        return new CatalogPage(items, all.size());
    }

    public ComponentDetail detail(String id) {
        requireId(id, "id");
        return products.findById(id).map(this::toDetail)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Componente no encontrado"));
    }

    public OfferSnapshot offer(String offerId) {
        requireId(offerId, "offerId");
        return products.findAll().stream()
                .flatMap(product -> product.getOffers().stream()
                        .filter(offer -> offer.id().equals(offerId))
                        .map(offer -> new OfferSnapshot(offer.id(), product.getId(), product.getName(),
                                offer.sellerId(), offer.priceArs(), offer.stock(), offer.isAvailable())))
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Oferta no encontrada"));
    }

    /**
     * Descuento interno de stock al confirmarse una reserva de inventory-service.
     */
    @Transactional
    public OfferSnapshot decreaseStock(String offerId, int quantity, String apiKey) {
        requireKey(apiKey);
        requireId(offerId, "offerId");
        requireQuantity(quantity);
        Product product = products.findAll().stream()
                .filter(candidate -> candidate.getOffers().stream()
                        .anyMatch(offer -> offer.id().equals(offerId)))
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Oferta no encontrada"));
        Offer offer = product.getOffers().stream()
                .filter(candidate -> candidate.id().equals(offerId))
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Oferta no encontrada"));
        if (offer.stock() < quantity) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "stock insuficiente");
        }
        Offer updated = new Offer(offer.id(), offer.sellerId(), offer.published(), offer.active(),
                offer.priceArs(), offer.stock() - quantity);
        product.getOffers().removeIf(candidate -> candidate.id().equals(offerId));
        product.addOffer(updated);
        products.save(product);
        return new OfferSnapshot(updated.id(), product.getId(), product.getName(),
                updated.sellerId(), updated.priceArs(), updated.stock(), updated.isAvailable());
    }

    /**
     * Descuento multi-ítem al confirmar una reserva. Es atómico (si un ítem no
     * alcanza no se aplica ninguno) e idempotente por operationId: reintentar la
     * misma confirmación no vuelve a descontar lo ya aplicado.
     */
    @Transactional
    public List<OfferSnapshot> decreaseStockBatch(String operationId,
                                                  List<StockDecrementItem> items,
                                                  String apiKey) {
        requireKey(apiKey);
        validateDecreaseBatch(operationId, items);

        List<PendingDecrement> pending = new ArrayList<>();
        for (StockDecrementItem item : items) {
            if (decrements.existsById(ledgerId(operationId, item.offerId()))) {
                continue;
            }
            Product product = findProductByOffer(item.offerId());
            Offer offer = product.getOffers().stream()
                    .filter(candidate -> candidate.id().equals(item.offerId()))
                    .findFirst()
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                            "Oferta no encontrada"));
            if (offer.stock() < item.quantity()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "stock insuficiente");
            }
            pending.add(new PendingDecrement(product, offer, item.quantity()));
        }

        List<OfferSnapshot> applied = new ArrayList<>();
        Instant now = Instant.now();
        for (PendingDecrement entry : pending) {
            Offer offer = entry.offer();
            Offer updated = new Offer(offer.id(), offer.sellerId(), offer.published(), offer.active(),
                    offer.priceArs(), offer.stock() - entry.quantity());
            entry.product().getOffers().removeIf(candidate -> candidate.id().equals(offer.id()));
            entry.product().addOffer(updated);
            products.save(entry.product());
            decrements.save(new StockDecrement(ledgerId(operationId, offer.id()), operationId,
                    offer.id(), entry.quantity(), now));
            applied.add(toSnapshot(entry.product(), updated));
        }
        return applied;
    }

    private record PendingDecrement(Product product, Offer offer, int quantity) {
    }

    private void validateDecreaseBatch(String operationId, List<StockDecrementItem> items) {
        requireId(operationId, "operationId");
        if (items == null || items.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "items es obligatorio");
        }
        if (items.size() > MAX_BATCH_ITEMS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "items no puede superar los " + MAX_BATCH_ITEMS + " elementos");
        }
        Set<String> offerIds = new HashSet<>();
        for (StockDecrementItem item : items) {
            if (item == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "ítem de descuento inválido");
            }
            requireId(item.offerId(), "offerId");
            requireQuantity(item.quantity());
            if (!offerIds.add(item.offerId())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "oferta repetida en el descuento");
            }
        }
    }

    private String ledgerId(String operationId, String offerId) {
        return operationId + ":" + offerId;
    }

    /**
     * Publicación de una oferta por parte de seller-service. Una oferta por vendedor y producto.
     */
    @Transactional
    public OfferSnapshot createOffer(String apiKey, String productId, String sellerId,
                                     BigDecimal priceArs, int stock) {
        requireKey(apiKey);
        requireId(productId, "productId");
        requireId(sellerId, "sellerId");
        validatePriceAndStock(priceArs, stock);
        Product product = products.findById(productId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Componente no encontrado"));
        if (product.getOffers().stream().anyMatch(offer -> offer.sellerId().equals(sellerId))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "el vendedor ya tiene una oferta para este producto");
        }
        Offer offer = new Offer("offer-" + UUID.randomUUID(), sellerId, true, true, priceArs, stock);
        product.addOffer(offer);
        products.save(product);
        return toSnapshot(product, offer);
    }

    /**
     * Actualización de precio y stock de una oferta propia, desde seller-service.
     */
    @Transactional
    public OfferSnapshot updateOffer(String apiKey, String offerId, String sellerId,
                                     BigDecimal priceArs, int stock) {
        requireKey(apiKey);
        requireId(offerId, "offerId");
        requireId(sellerId, "sellerId");
        validatePriceAndStock(priceArs, stock);
        Product product = findProductByOffer(offerId);
        Offer offer = product.getOffers().stream()
                .filter(candidate -> candidate.id().equals(offerId))
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Oferta no encontrada"));
        if (!offer.sellerId().equals(sellerId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "la oferta pertenece a otro vendedor");
        }
        Offer updated = new Offer(offer.id(), offer.sellerId(), offer.published(), offer.active(),
                priceArs, stock);
        product.getOffers().removeIf(candidate -> candidate.id().equals(offerId));
        product.addOffer(updated);
        products.save(product);
        return toSnapshot(product, updated);
    }

    public List<OfferSnapshot> offersBySeller(String apiKey, String sellerId) {
        requireKey(apiKey);
        requireId(sellerId, "sellerId");
        return products.findAll().stream()
                .flatMap(product -> product.getOffers().stream()
                        .filter(offer -> offer.sellerId().equals(sellerId))
                        .map(offer -> toSnapshot(product, offer)))
                .sorted(Comparator.comparing(OfferSnapshot::offerId))
                .toList();
    }

    private Product findProductByOffer(String offerId) {
        return products.findAll().stream()
                .filter(product -> product.getOffers().stream()
                        .anyMatch(offer -> offer.id().equals(offerId)))
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Oferta no encontrada"));
    }

    private OfferSnapshot toSnapshot(Product product, Offer offer) {
        return new OfferSnapshot(offer.id(), product.getId(), product.getName(), offer.sellerId(),
                offer.priceArs(), offer.stock(), offer.isAvailable());
    }

    private void validatePriceAndStock(BigDecimal priceArs, int stock) {
        if (priceArs == null || priceArs.compareTo(BigDecimal.ZERO) <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "priceArs debe ser > 0");
        }
        if (priceArs.compareTo(MAX_PRICE) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "priceArs no puede superar " + MAX_PRICE.toPlainString());
        }
        if (stock < 0 || stock > MAX_STOCK) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "stock debe estar entre 0 y " + MAX_STOCK);
        }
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

    private void requireQuantity(int quantity) {
        if (quantity < 1 || quantity > MAX_QUANTITY) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "quantity debe estar entre 1 y " + MAX_QUANTITY);
        }
    }

    private void requireKey(String apiKey) {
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

    private ComponentDetail toDetail(Product product) {
        List<OfferDetail> offers = product.getOffers().stream()
                .filter(Offer::isAvailable)
                .map(offer -> new OfferDetail(offer.id(), offer.sellerId(), offer.priceArs(), offer.stock()))
                .toList();
        return new ComponentDetail(product.getId(), product.getName(), product.getCategory(),
                product.getSpecifications(), offers);
    }

    private boolean matches(ComponentSummary summary, Map<String, String> filters) {
        return filters.entrySet().stream()
                .allMatch(entry -> entry.getValue().equals(summary.specifications().get(entry.getKey())));
    }

    private boolean matchesName(ComponentSummary summary, String query) {
        return query == null || query.isBlank()
                || summary.name().toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT));
    }

    private boolean matchesPrice(ComponentSummary summary, BigDecimal min, BigDecimal max) {
        if (min == null && max == null) {
            return true;
        }
        if (summary.cheapestPriceArs() == null) {
            return false;
        }
        return (min == null || summary.cheapestPriceArs().compareTo(min) >= 0)
                && (max == null || summary.cheapestPriceArs().compareTo(max) <= 0);
    }

    private ComponentSummary toSummary(Product product) {
        List<Offer> available = product.getOffers().stream().filter(Offer::isAvailable).toList();
        BigDecimal cheapest = available.stream()
                .map(Offer::priceArs)
                .min(Comparator.naturalOrder())
                .orElse(null);
        return new ComponentSummary(product.getId(), product.getName(), product.getCategory(),
                product.getSpecifications(), !available.isEmpty(), cheapest);
    }
}
