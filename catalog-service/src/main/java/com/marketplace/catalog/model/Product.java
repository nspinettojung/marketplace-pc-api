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

    @ElementCollection
    @CollectionTable(name = "product_specifications", joinColumns = @JoinColumn(name = "product_id"))
    @MapKeyColumn(name = "attribute_name")
    @Column(name = "attribute_value")
    private Map<String, String> specifications = new HashMap<>();

    @ElementCollection
    @CollectionTable(name = "product_offers", joinColumns = @JoinColumn(name = "product_id"))
    private Set<Offer> offers = new HashSet<>();

    protected Product() {
    }

    public Product(String id, String name, String category, Map<String, String> specifications) {
        this.id = id;
        this.name = name;
        this.category = category;
        this.specifications = new HashMap<>(specifications);
    }

    public void addOffer(Offer offer) {
        offers.add(offer);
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

    public Map<String, String> getSpecifications() {
        return specifications;
    }

    public Set<Offer> getOffers() {
        return offers;
    }
}
