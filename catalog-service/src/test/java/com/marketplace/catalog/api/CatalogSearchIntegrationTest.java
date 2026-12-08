package com.marketplace.catalog.api;

import com.marketplace.catalog.domain.Offer;
import com.marketplace.catalog.model.Product;
import com.marketplace.catalog.repository.ProductRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class CatalogSearchIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired ProductRepository products;

    @BeforeEach
    void clearData() {
        products.deleteAll();
    }

    private void seed(String id, String name, String category, Map<String, String> specs, Offer... offers) {
        Product product = new Product(id, name, category, specs);
        for (Offer offer : offers) {
            product.addOffer(offer);
        }
        products.save(product);
    }

    @Test
    void filtersBySingleSpecification() throws Exception {
        seed("cpu-am5", "Ryzen 7 9800X3D", "CPU", Map.of("socket", "AM5"),
                new Offer("o1", "seller-1", true, true, new BigDecimal("500000"), 2));
        seed("cpu-lga", "Core i9", "CPU", Map.of("socket", "LGA1700"),
                new Offer("o2", "seller-1", true, true, new BigDecimal("400000"), 2));
        seed("gpu-1", "RTX 5070", "GPU", Map.of("memory_type", "GDDR7"),
                new Offer("o3", "seller-1", true, true, new BigDecimal("900000"), 2));

        mockMvc.perform(get("/api/v1/catalog/components").param("socket", "AM5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value("cpu-am5"))
                .andExpect(jsonPath("$.items[0].specifications.socket").value("AM5"))
                .andExpect(jsonPath("$.items[0].cheapestPriceArs").value(500000));
    }

    @Test
    void combinesSpecificationFiltersAndPriceRange() throws Exception {
        seed("cpu-cheap", "Ryzen 5", "CPU", Map.of("socket", "AM5", "memory_type", "DDR5"),
                new Offer("o1", "seller-1", true, true, new BigDecimal("400000"), 2));
        seed("cpu-expensive", "Ryzen 9", "CPU", Map.of("socket", "AM5", "memory_type", "DDR5"),
                new Offer("o2", "seller-1", true, true, new BigDecimal("700000"), 2));
        seed("cpu-ddr4", "Ryzen 7", "CPU", Map.of("socket", "AM5", "memory_type", "DDR4"),
                new Offer("o3", "seller-1", true, true, new BigDecimal("450000"), 2));
        seed("cpu-lga", "Core i9", "CPU", Map.of("socket", "LGA1700", "memory_type", "DDR5"),
                new Offer("o4", "seller-1", true, true, new BigDecimal("300000"), 2));
        seed("cpu-no-offer", "Ryzen 3", "CPU", Map.of("socket", "AM5", "memory_type", "DDR5"),
                new Offer("o5", "seller-1", true, false, new BigDecimal("100000"), 2));

        mockMvc.perform(get("/api/v1/catalog/components")
                        .param("socket", "AM5").param("memory_type", "DDR5")
                        .param("minPrice", "400000").param("maxPrice", "500000"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value("cpu-cheap"));

        mockMvc.perform(get("/api/v1/catalog/components")
                        .param("socket", "AM5").param("memory_type", "DDR5")
                        .param("minPrice", "700000").param("maxPrice", "700000"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].id").value("cpu-expensive"));
    }

    @Test
    void returnsEmptyPageWhenNoComponentMatches() throws Exception {
        seed("cpu-am5", "Ryzen 7", "CPU", Map.of("socket", "AM5"),
                new Offer("o1", "seller-1", true, true, new BigDecimal("500000"), 2));
        seed("gpu-ddr4", "RTX 5070", "GPU", Map.of("memory_type", "DDR4"),
                new Offer("o2", "seller-1", true, true, new BigDecimal("900000"), 2));

        mockMvc.perform(get("/api/v1/catalog/components")
                        .param("socket", "AM5").param("memory_type", "DDR4"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0))
                .andExpect(jsonPath("$.items.length()").value(0));
    }

    @Test
    void searchesByNameIgnoringCaseAndCombinesWithFilters() throws Exception {
        seed("cpu-1", "Ryzen 7 9800X3D", "CPU", Map.of("socket", "AM5"),
                new Offer("o1", "seller-1", true, true, new BigDecimal("500000"), 2));
        seed("cpu-2", "Ryzen 5 7600", "CPU", Map.of("socket", "AM5"),
                new Offer("o2", "seller-1", true, true, new BigDecimal("400000"), 2));
        seed("cpu-3", "Core i9", "CPU", Map.of("socket", "LGA1700"),
                new Offer("o3", "seller-1", true, true, new BigDecimal("300000"), 2));

        mockMvc.perform(get("/api/v1/catalog/components").param("q", "ryzen"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.items[0].id").value("cpu-2"))
                .andExpect(jsonPath("$.items[1].id").value("cpu-1"));

        mockMvc.perform(get("/api/v1/catalog/components").param("q", "RYZEN").param("socket", "AM5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(2));

        mockMvc.perform(get("/api/v1/catalog/components").param("q", "ryzen").param("socket", "LGA1700"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0));
    }

    @Test
    void paginatesFilteredResults() throws Exception {
        for (int i = 1; i <= 4; i++) {
            seed("cpu-" + i, "Ryzen " + i, "CPU", Map.of("socket", "AM5"),
                    new Offer("o" + i, "seller-1", true, true,
                            new BigDecimal(String.valueOf(i * 100000)), 2));
        }
        seed("cpu-lga", "Core i9", "CPU", Map.of("socket", "LGA1700"),
                new Offer("o-lga", "seller-1", true, true, new BigDecimal("50000"), 2));

        mockMvc.perform(get("/api/v1/catalog/components")
                        .param("socket", "AM5").param("page", "0").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(4))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].id").value("cpu-1"))
                .andExpect(jsonPath("$.items[1].id").value("cpu-2"));

        mockMvc.perform(get("/api/v1/catalog/components")
                        .param("socket", "AM5").param("page", "1").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(4))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].id").value("cpu-3"))
                .andExpect(jsonPath("$.items[1].id").value("cpu-4"));
    }

    @Test
    void rejectsInvalidPriceRange() throws Exception {
        mockMvc.perform(get("/api/v1/catalog/components")
                        .param("minPrice", "500000").param("maxPrice", "100000"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/v1/catalog/components").param("minPrice", "-1"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/v1/catalog/components").param("maxPrice", "1000000000"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsOversizedQueryAndFilters() throws Exception {
        mockMvc.perform(get("/api/v1/catalog/components").param("q", "x".repeat(101)))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/v1/catalog/components").param("socket", "x".repeat(101)))
                .andExpect(status().isBadRequest());
    }
}
