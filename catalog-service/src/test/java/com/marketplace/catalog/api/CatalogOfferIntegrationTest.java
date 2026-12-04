package com.marketplace.catalog.api;

import com.marketplace.catalog.domain.Offer;
import com.marketplace.catalog.model.Product;
import com.marketplace.catalog.repository.ProductRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class CatalogOfferIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired ProductRepository products;
    @Value("${internal.api-key}") String internalApiKey;

    @BeforeEach
    void clearData() {
        products.deleteAll();
    }

    @Test
    void returnsOfferSnapshotForCartService() throws Exception {
        Product product = new Product("cpu-1", "Ryzen 5 7600", "CPU", Map.of("socket", "AM5"));
        product.addOffer(new Offer("offer-1", "seller-1", true, true, new BigDecimal("250000"), 3));
        product.addOffer(new Offer("offer-off", "seller-1", false, true, new BigDecimal("240000"), 3));
        products.save(product);

        mockMvc.perform(get("/api/v1/catalog/offers/offer-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.offerId").value("offer-1"))
                .andExpect(jsonPath("$.productId").value("cpu-1"))
                .andExpect(jsonPath("$.name").value("Ryzen 5 7600"))
                .andExpect(jsonPath("$.sellerId").value("seller-1"))
                .andExpect(jsonPath("$.priceArs").value(250000))
                .andExpect(jsonPath("$.stock").value(3))
                .andExpect(jsonPath("$.available").value(true));

        mockMvc.perform(get("/api/v1/catalog/offers/offer-off"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(false));
    }

    @Test
    void returnsNotFoundForUnknownOffer() throws Exception {
        mockMvc.perform(get("/api/v1/catalog/offers/no-existe"))
                .andExpect(status().isNotFound());
    }

    @Test
    void decreasesStockWithInternalKey() throws Exception {
        seedOffer(3);

        mockMvc.perform(post("/api/v1/catalog/offers/offer-1/stock/decrease")
                        .header("X-Internal-Api-Key", internalApiKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quantity\":2}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.offerId").value("offer-1"))
                .andExpect(jsonPath("$.stock").value(1))
                .andExpect(jsonPath("$.available").value(true));

        mockMvc.perform(get("/api/v1/catalog/offers/offer-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stock").value(1));
    }

    @Test
    void rejectsStockDecreaseWhenInsufficient() throws Exception {
        seedOffer(1);

        mockMvc.perform(post("/api/v1/catalog/offers/offer-1/stock/decrease")
                        .header("X-Internal-Api-Key", internalApiKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quantity\":2}"))
                .andExpect(status().isConflict());

        mockMvc.perform(get("/api/v1/catalog/offers/offer-1"))
                .andExpect(jsonPath("$.stock").value(1));
    }

    @Test
    void rejectsStockDecreaseWithoutInternalKey() throws Exception {
        seedOffer(3);

        mockMvc.perform(post("/api/v1/catalog/offers/offer-1/stock/decrease")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quantity\":1}"))
                .andExpect(status().isUnauthorized());
    }

    private void seedOffer(int stock) {
        Product product = new Product("cpu-1", "Ryzen 5 7600", "CPU", Map.of("socket", "AM5"));
        product.addOffer(new Offer("offer-1", "seller-1", true, true, new BigDecimal("250000"), stock));
        products.save(product);
    }
}
