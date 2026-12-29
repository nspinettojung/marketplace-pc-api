package com.marketplace.catalog.api;

import com.marketplace.catalog.domain.Offer;
import com.marketplace.catalog.model.Product;
import com.marketplace.catalog.repository.ProductRepository;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class CatalogSqlSearchIntegrationTest {

    private static final String INTERNAL_KEY = "clave-interna-para-desarrollo-1234567890";

    @Autowired MockMvc mockMvc;
    @Autowired ProductRepository products;
    @Autowired EntityManagerFactory entityManagerFactory;

    @BeforeEach
    void clearData() {
        products.deleteAll();
    }

    private Product seed(String id, String name, String category, Map<String, String> specs,
                         BigDecimal price, Instant createdAt) {
        Product product = new Product(id, name, category, specs);
        if (createdAt != null) {
            ReflectionTestUtils.setField(product, "createdAt", createdAt);
        }
        product.addOffer(new Offer("offer-" + id, "seller-1", true, true, price, 3));
        return products.save(product);
    }

    private Product seed(String id, String name, String category, Map<String, String> specs, String price) {
        return seed(id, name, category, specs, new BigDecimal(price), null);
    }

    @Test
    void searchesByNameBrandAndCategoryAndEscapesLikeWildcards() throws Exception {
        seed("cpu-1", "Ryzen 7 9800X3D", "CPU", Map.of("brand", "AMD"), "500000");
        seed("gpu-1", "RTX 5070", "GPU", Map.of("brand", "NVIDIA"), "900000");
        seed("ram-1", "Fury 32GB", "RAM", Map.of("brand", "Kingston"), "120000");

        mockMvc.perform(get("/api/v1/catalog/components").param("q", "nvidia"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value("gpu-1"));

        mockMvc.perform(get("/api/v1/catalog/components").param("q", "gpu"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value("gpu-1"));

        mockMvc.perform(get("/api/v1/catalog/components").param("q", "%"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0));

        mockMvc.perform(get("/api/v1/catalog/components").param("q", "_"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0));
    }

    @Test
    void filtersByCategorySpecificationsAndPriceRange() throws Exception {
        seed("cpu-am5", "Ryzen 7", "CPU", Map.of("socket", "AM5", "brand", "AMD"), "500000");
        seed("cpu-am5-cheap", "Ryzen 5", "CPU", Map.of("socket", "AM5", "brand", "AMD"), "300000");
        seed("cpu-lga", "Core i9", "CPU", Map.of("socket", "LGA1700", "brand", "Intel"), "400000");
        seed("mobo-am5", "ASUS B650", "MOTHERBOARD", Map.of("socket", "AM5", "brand", "ASUS"), "250000");

        mockMvc.perform(get("/api/v1/catalog/components").param("category", "cpu"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(3));

        mockMvc.perform(get("/api/v1/catalog/components")
                        .param("category", "CPU").param("socket", "AM5")
                        .param("minPrice", "400000").param("maxPrice", "550000"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value("cpu-am5"));

        mockMvc.perform(get("/api/v1/catalog/components")
                        .param("category", "GPU").param("brand", "AMD"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0));
    }

    @Test
    void ordersByPriceDescendingAndNewest() throws Exception {
        Instant base = Instant.parse("2026-01-01T00:00:00Z");
        seed("cheap-old", "Ryzen 5", "CPU", Map.of(), new BigDecimal("100000"), base);
        seed("expensive-mid", "Ryzen 7", "CPU", Map.of(), new BigDecimal("900000"), base.plusSeconds(3600));
        seed("mid-new", "Ryzen 9", "CPU", Map.of(), new BigDecimal("500000"), base.plusSeconds(7200));

        mockMvc.perform(get("/api/v1/catalog/components").param("sort", "PRICE_DESC"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.items[0].id").value("expensive-mid"))
                .andExpect(jsonPath("$.items[1].id").value("mid-new"))
                .andExpect(jsonPath("$.items[2].id").value("cheap-old"));

        mockMvc.perform(get("/api/v1/catalog/components").param("sort", "NEWEST"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value("mid-new"))
                .andExpect(jsonPath("$.items[1].id").value("expensive-mid"))
                .andExpect(jsonPath("$.items[2].id").value("cheap-old"));
    }

    @Test
    void appliesBasicRelevanceOnlyWhenRequested() throws Exception {
        seed("exact", "Ryzen", "CPU", Map.of(), "900000");
        seed("prefix", "Ryzen 7 9800X3D", "CPU", Map.of(), "800000");
        seed("contains", "AMD Ryzen 5 7600", "CPU", Map.of(), "700000");
        seed("brand", "Procesador X", "CPU", Map.of("brand", "Ryzen"), "600000");

        mockMvc.perform(get("/api/v1/catalog/components").param("q", "ryzen"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(4))
                .andExpect(jsonPath("$.items[0].id").value("brand"))
                .andExpect(jsonPath("$.items[1].id").value("contains"))
                .andExpect(jsonPath("$.items[2].id").value("prefix"))
                .andExpect(jsonPath("$.items[3].id").value("exact"));

        mockMvc.perform(get("/api/v1/catalog/components").param("q", "ryzen").param("sort", "RELEVANCE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value("exact"))
                .andExpect(jsonPath("$.items[1].id").value("prefix"))
                .andExpect(jsonPath("$.items[2].id").value("contains"))
                .andExpect(jsonPath("$.items[3].id").value("brand"));
    }

    @Test
    void paginatesFilteredResultsInSqlWithoutNPlusOne() throws Exception {
        for (int i = 1; i <= 12; i++) {
            seed("cpu-" + i, "Ryzen " + i, "CPU", Map.of("socket", "AM5"),
                    new BigDecimal(String.valueOf(i * 100000)), null);
        }
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.clear();

        mockMvc.perform(get("/api/v1/catalog/components")
                        .param("socket", "AM5").param("minPrice", "300000")
                        .param("page", "1").param("size", "3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(10))
                .andExpect(jsonPath("$.items.length()").value(3))
                .andExpect(jsonPath("$.items[0].id").value("cpu-6"))
                .andExpect(jsonPath("$.items[2].id").value("cpu-8"));

        long statements = statistics.getPrepareStatementCount();
        assertTrue(statements <= 3,
                "la paginación debe resolverse en SQL sin N+1: " + statements + " sentencias");
    }

    @Test
    void keepsDenormalizedMinPriceInSyncWithOfferChanges() throws Exception {
        seed("cpu-1", "Ryzen 7", "CPU", Map.of(), "500000");

        String cheaperOfferId = mockMvc.perform(post("/api/v1/catalog/offers")
                        .header("X-Internal-Api-Key", INTERNAL_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":\"cpu-1\",\"sellerId\":\"seller-2\","
                                + "\"priceArs\":300000,\"stock\":2}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()
                .replaceAll(".*\"offerId\":\"([^\"]+)\".*", "$1");

        mockMvc.perform(get("/api/v1/catalog/components").param("maxPrice", "350000"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].cheapestPriceArs").value(300000));

        mockMvc.perform(put("/api/v1/catalog/offers/offer-cpu-1")
                        .header("X-Internal-Api-Key", INTERNAL_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sellerId\":\"seller-1\",\"priceArs\":600000,\"stock\":0}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/catalog/components").param("minPrice", "300000").param("maxPrice", "350000"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].cheapestPriceArs").value(300000));

        // Agotar el stock de la única oferta disponible deja el producto sin precio mínimo.
        mockMvc.perform(post("/api/v1/catalog/offers/" + cheaperOfferId + "/stock/decrease")
                        .header("X-Internal-Api-Key", INTERNAL_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quantity\":2}"))
                .andExpect(status().isOk());

        assertNull(products.findById("cpu-1").orElseThrow().getMinPriceArs());
        mockMvc.perform(get("/api/v1/catalog/components").param("minPrice", "0"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0));
    }

    @Test
    void rejectsInvalidSortOption() throws Exception {
        mockMvc.perform(get("/api/v1/catalog/components").param("sort", "UNKNOWN"))
                .andExpect(status().isBadRequest());
    }
}
