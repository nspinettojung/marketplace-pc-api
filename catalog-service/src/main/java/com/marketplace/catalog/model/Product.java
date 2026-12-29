package com.marketplace.catalog.model;

import com.marketplace.catalog.domain.Offer;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapKeyColumn;
import jakarta.persistence.Table;
import org.hibernate.annotations.BatchSize;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

@Entity
@Table(name = "products")
public class Product {

    @Id
    private String id;
    private String name;
    private String category;

    @Column(name = "min_price_ars", precision = 38, scale = 2)
    private BigDecimal minPriceArs;

    @Column(name = "created_at")
    private Instant createdAt;

    @ElementCollection
    @CollectionTable(name = "product_specifications", joinColumns = @JoinColumn(name = "product_id"))
    @MapKeyColumn(name = "attribute_name")
    @Column(name = "attribute_value")
    @BatchSize(size = 100)
    private Map<String, String> specifications = new HashMap<>();

    @ElementCollection
    @CollectionTable(name = "product_offers", joinColumns = @JoinColumn(name = "product_id"))
    @BatchSize(size = 100)
    private Set<Offer> offers = new HashSet<>();

    protected Product() {
    }

    public Product(String id, String name, String category, Map<String, String> specifications) {
        this.id = id;
        this.name = name;
        this.category = category;
        this.specifications = new HashMap<>(specifications);
        this.createdAt = Instant.now();
    }

    public void addOffer(Offer offer) {
        offers.add(offer);
        refreshMinPrice();
    }

    public void replaceOffer(String offerId, Offer updated) {
        offers.removeIf(offer -> offer.id().equals(offerId));
        offers.add(updated);
        refreshMinPrice();
    }

    /**
     * Recalcula el precio mínimo de las ofertas disponibles para que el
     * filtrado y ordenamiento en SQL no tengan que leer la tabla de ofertas.
     */
    public void refreshMinPrice() {
        this.minPriceArs = offers.stream()
                .filter(Offer::isAvailable)
                .map(Offer::priceArs)
                .min(Comparator.naturalOrder())
                .orElse(null);
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getCategory() {
        return category;
    }

    public BigDecimal getMinPriceArs() {
        return minPriceArs;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Map<String, String> getSpecifications() {
        return specifications;
    }

    public Set<Offer> getOffers() {
        return offers;
    }
}
