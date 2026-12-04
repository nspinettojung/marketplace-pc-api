package com.marketplace.catalog.service;

import com.marketplace.catalog.domain.Offer;
import com.marketplace.catalog.model.Product;
import com.marketplace.catalog.repository.ProductRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
public class CatalogService {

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

    private final ProductRepository products;
    private final String internalApiKey;

    public CatalogService(ProductRepository products,
                          @Value("${internal.api-key}") String internalApiKey) {
        this.products = products;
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
        return products.findById(id).map(this::toDetail)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Componente no encontrado"));
    }

    public OfferSnapshot offer(String offerId) {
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
        if (quantity <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "quantity debe ser > 0");
        }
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
     * Publicación de una oferta por parte de seller-service. Una oferta por vendedor y producto.
     */
    @Transactional
    public OfferSnapshot createOffer(String apiKey, String productId, String sellerId,
                                     BigDecimal priceArs, int stock) {
        requireKey(apiKey);
        if (productId == null || productId.isBlank() || sellerId == null || sellerId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "productId y sellerId son obligatorios");
        }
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
        if (sellerId == null || sellerId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "sellerId es obligatorio");
        }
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
        if (stock < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "stock no puede ser negativo");
        }
    }

    private void requireKey(String apiKey) {
        if (apiKey == null || !apiKey.equals(internalApiKey)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "clave interna inválida");
        }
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
