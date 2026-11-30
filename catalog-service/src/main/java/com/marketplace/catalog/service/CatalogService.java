package com.marketplace.catalog.service;

import com.marketplace.catalog.domain.Offer;
import com.marketplace.catalog.model.Product;
import com.marketplace.catalog.repository.ProductRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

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

    public CatalogService(ProductRepository products) {
        this.products = products;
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
