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
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class CatalogListIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired ProductRepository products;
    @Autowired EntityManagerFactory entityManagerFactory;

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
    void listsComponentsWithSummarySpecsAndAvailability() throws Exception {
        seed("cpu-881", "Ryzen 7 9800X3D", "CPU", Map.of("socket", "AM5"),
                new Offer("offer-1", "seller-1", true, true, new BigDecimal("489990"), 3),
                new Offer("offer-2", "seller-2", true, true, new BigDecimal("499990"), 1));
        seed("gpu-201", "RTX 5070", "GPU", Map.of("memory_type", "GDDR7"),
                new Offer("offer-3", "seller-1", true, true, new BigDecimal("899990"), 2));

        mockMvc.perform(get("/api/v1/catalog/components"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].id").value("cpu-881"))
                .andExpect(jsonPath("$.items[0].name").value("Ryzen 7 9800X3D"))
                .andExpect(jsonPath("$.items[0].specifications.socket").value("AM5"))
                .andExpect(jsonPath("$.items[0].hasAvailableOffers").value(true))
                .andExpect(jsonPath("$.items[0].cheapestPriceArs").value(489990));
    }

    @Test
    void ordersComponentsByCheapestAvailableOffer() throws Exception {
        seed("aaa-gpu", "RTX 5070", "GPU", Map.of(),
                new Offer("o-gpu", "seller-1", true, true, new BigDecimal("900000"), 1));
        seed("zzz-cpu", "Ryzen 7 9800X3D", "CPU", Map.of(),
                new Offer("o-cpu-1", "seller-1", true, true, new BigDecimal("600000"), 1),
                new Offer("o-cpu-2", "seller-2", true, true, new BigDecimal("500000"), 1));

        mockMvc.perform(get("/api/v1/catalog/components"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value("zzz-cpu"))
                .andExpect(jsonPath("$.items[1].id").value("aaa-gpu"));
    }

    @Test
    void excludesUnavailableOffersAndMarksComponentsWithoutOffers() throws Exception {
        seed("only-inactive", "Sin ofertas vigentes", "CPU", Map.of(),
                new Offer("o-inactive", "seller-1", true, false, new BigDecimal("100000"), 5));
        seed("mixed", "Con oferta vigente", "GPU", Map.of(),
                new Offer("o-inactive-cheap", "seller-1", true, false, new BigDecimal("100000"), 5),
                new Offer("o-active", "seller-2", true, true, new BigDecimal("700000"), 1));

        mockMvc.perform(get("/api/v1/catalog/components"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.items[0].id").value("mixed"))
                .andExpect(jsonPath("$.items[0].cheapestPriceArs").value(700000))
                .andExpect(jsonPath("$.items[1].id").value("only-inactive"))
                .andExpect(jsonPath("$.items[1].hasAvailableOffers").value(false));
    }

    @Test
    void paginatesComponents() throws Exception {
        seed("cpu-881", "CPU", "CPU", Map.of(),
                new Offer("o1", "seller-1", true, true, new BigDecimal("300000"), 1));
        seed("gpu-201", "GPU", "GPU", Map.of(),
                new Offer("o2", "seller-1", true, true, new BigDecimal("200000"), 1));
        seed("ram-301", "RAM", "RAM", Map.of(),
                new Offer("o3", "seller-1", true, true, new BigDecimal("100000"), 1));

        mockMvc.perform(get("/api/v1/catalog/components").param("page", "0").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.items.length()").value(2));

        mockMvc.perform(get("/api/v1/catalog/components").param("page", "1").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.items.length()").value(1));
    }

    @Test
    void listsCatalogWithoutNPlusOneQueries() throws Exception {
        for (int i = 0; i < 20; i++) {
            seed("cpu-" + i, "CPU " + i, "CPU", Map.of("socket", "AM5"),
                    new Offer("offer-" + i, "seller-1", true, true,
                            new BigDecimal("100000"), 5));
        }
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.clear();

        mockMvc.perform(get("/api/v1/catalog/components").param("size", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(20));

        long statements = statistics.getPrepareStatementCount();
        assertTrue(statements <= 3,
                "el listado no debería disparar N+1: " + statements + " sentencias");
    }

    @Test
    void rejectsInvalidPagination() throws Exception {
        mockMvc.perform(get("/api/v1/catalog/components").param("page", "-1"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/catalog/components").param("size", "0"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsOversizedPage() throws Exception {
        mockMvc.perform(get("/api/v1/catalog/components").param("size", "101"))
                .andExpect(status().isBadRequest());
    }
}
