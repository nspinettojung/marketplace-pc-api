package com.marketplace.catalog.service;

import com.marketplace.catalog.model.Product;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.MapJoin;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import org.springframework.data.jpa.domain.Specification;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Filtros y orden del catálogo resueltos en SQL (sin cargar el catálogo
 * completo en memoria).
 */
public final class CatalogSpecifications {

    private static final String BRAND_ATTRIBUTE = "brand";
    private static final char LIKE_ESCAPE = '\\';

    private CatalogSpecifications() {
    }

    public static Specification<Product> search(CatalogQuery query) {
        return (root, criteriaQuery, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (query.category() != null && !query.category().isBlank()) {
                predicates.add(cb.equal(cb.lower(root.get("category")),
                        query.category().toLowerCase(Locale.ROOT)));
            }
            if (query.minPrice() != null) {
                predicates.add(cb.and(cb.isNotNull(root.get("minPriceArs")),
                        cb.greaterThanOrEqualTo(root.get("minPriceArs"), query.minPrice())));
            }
            if (query.maxPrice() != null) {
                predicates.add(cb.and(cb.isNotNull(root.get("minPriceArs")),
                        cb.lessThanOrEqualTo(root.get("minPriceArs"), query.maxPrice())));
            }
            if (query.hasQuery()) {
                String pattern = "%" + escapeLike(query.q().toLowerCase(Locale.ROOT)) + "%";
                MapJoin<Product, String, String> brand = root.joinMap("specifications", JoinType.LEFT);
                brand.on(cb.equal(brand.key(), BRAND_ATTRIBUTE));
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("name")), pattern, LIKE_ESCAPE),
                        cb.like(cb.lower(root.get("category")), pattern, LIKE_ESCAPE),
                        cb.like(cb.lower(brand.value()), pattern, LIKE_ESCAPE)));
            }
            for (Map.Entry<String, String> filter : query.specFilters().entrySet()) {
                MapJoin<Product, String, String> spec = root.joinMap("specifications");
                predicates.add(cb.and(cb.equal(spec.key(), filter.getKey()),
                        cb.equal(spec.value(), filter.getValue())));
            }

            // La query de count no debe llevar ORDER BY.
            if (criteriaQuery.getResultType() == Product.class) {
                criteriaQuery.orderBy(orders(root, cb, query));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }

    private static List<Order> orders(Root<Product> root, CriteriaBuilder cb, CatalogQuery query) {
        Expression<Integer> priceNullFlag = cb.<Integer>selectCase()
                .when(cb.isNull(root.get("minPriceArs")), 1)
                .otherwise(0);
        Expression<Integer> createdNullFlag = cb.<Integer>selectCase()
                .when(cb.isNull(root.get("createdAt")), 1)
                .otherwise(0);
        Expression<Integer> relevance = query.hasQuery() ? relevance(root, cb, query) : null;
        List<Order> orders = new ArrayList<>();

        switch (query.sort()) {
            case PRICE_ASC, PRICE_DESC -> {
                orders.add(cb.asc(priceNullFlag));
                orders.add(query.sort() == CatalogQuery.SortOption.PRICE_ASC
                        ? cb.asc(root.get("minPriceArs")) : cb.desc(root.get("minPriceArs")));
                if (relevance != null) {
                    orders.add(cb.asc(relevance));
                }
                orders.add(cb.asc(root.get("id")));
            }
            case NEWEST -> {
                orders.add(cb.asc(createdNullFlag));
                orders.add(cb.desc(root.get("createdAt")));
                orders.add(cb.desc(root.get("id")));
            }
            case RELEVANCE -> {
                if (relevance != null) {
                    orders.add(cb.asc(relevance));
                }
                orders.add(cb.asc(priceNullFlag));
                orders.add(cb.asc(root.get("minPriceArs")));
                orders.add(cb.asc(root.get("id")));
            }
        }
        return orders;
    }

    /** Coincidencia exacta > prefijo > subcadenas en nombre > marca/categoría. */
    private static Expression<Integer> relevance(Root<Product> root, CriteriaBuilder cb, CatalogQuery query) {
        String q = query.q().toLowerCase(Locale.ROOT);
        String escaped = escapeLike(q);
        Expression<String> name = cb.lower(root.get("name"));
        return cb.<Integer>selectCase()
                .when(cb.equal(name, q), 0)
                .when(cb.like(name, escaped + "%", LIKE_ESCAPE), 1)
                .when(cb.like(name, "%" + escaped + "%", LIKE_ESCAPE), 2)
                .otherwise(3);
    }

    private static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
