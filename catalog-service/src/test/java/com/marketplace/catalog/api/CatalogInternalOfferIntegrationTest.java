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
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class CatalogInternalOfferIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired ProductRepository products;
    @Value("${internal.api-key}") String internalApiKey;

    @BeforeEach
    void setUp() {
        products.deleteAll();
        Product product = new Product("cpu-1", "Ryzen 5 7600", "CPU", Map.of("socket", "AM5"));
        products.save(product);
    }

    @Test
    void createsOfferWithInternalKey() throws Exception {
        mockMvc.perform(post("/api/v1/catalog/offers")
                        .header("X-Internal-Api-Key", internalApiKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"productId":"cpu-1","sellerId":"seller-9",
                                 "priceArs":250000,"stock":4}"""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.offerId").exists())
                .andExpect(jsonPath("$.productId").value("cpu-1"))
                .andExpect(jsonPath("$.sellerId").value("seller-9"))
                .andExpect(jsonPath("$.priceArs").value(250000))
                .andExpect(jsonPath("$.stock").value(4))
                .andExpect(jsonPath("$.available").value(true));

        mockMvc.perform(get("/api/v1/catalog/components/cpu-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.offers[0].sellerId").value("seller-9"))
                .andExpect(jsonPath("$.offers[0].priceArs").value(250000));
    }

    @Test
    void rejectsDuplicateOfferForSameSellerAndProduct() throws Exception {
        createOffer("seller-9", 250000, 4);

        mockMvc.perform(post("/api/v1/catalog/offers")
                        .header("X-Internal-Api-Key", internalApiKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(offerJson("seller-9", 300000, 1)))
                .andExpect(status().isConflict());
    }

    @Test
    void rejectsOfferForUnknownProduct() throws Exception {
        mockMvc.perform(post("/api/v1/catalog/offers")
                        .header("X-Internal-Api-Key", internalApiKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"productId":"no-existe","sellerId":"seller-9",
                                 "priceArs":250000,"stock":4}"""))
                .andExpect(status().isNotFound());
    }

    @Test
    void rejectsOfferWithInvalidFields() throws Exception {
        mockMvc.perform(post("/api/v1/catalog/offers")
                        .header("X-Internal-Api-Key", internalApiKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(offerJson("seller-9", 0, 1)))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/catalog/offers")
                        .header("X-Internal-Api-Key", internalApiKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(offerJson("seller-9", 250000, -1)))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/catalog/offers")
                        .header("X-Internal-Api-Key", internalApiKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(offerJson(" ", 250000, 1)))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/catalog/offers")
                        .header("X-Internal-Api-Key", internalApiKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(offerJson("seller-9", 1_000_000_000L, 1)))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/catalog/offers")
                        .header("X-Internal-Api-Key", internalApiKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(offerJson("seller-9", 250000, 1_000_001)))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/catalog/offers")
                        .header("X-Internal-Api-Key", internalApiKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(offerJson("seller 9", 250000, 1)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void updatesPriceAndStock() throws Exception {
        String offerId = createOffer("seller-9", 250000, 4);

        mockMvc.perform(put("/api/v1/catalog/offers/{offerId}", offerId)
                        .header("X-Internal-Api-Key", internalApiKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sellerId":"seller-9","priceArs":270000,"stock":0}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.offerId").value(offerId))
                .andExpect(jsonPath("$.priceArs").value(270000))
                .andExpect(jsonPath("$.stock").value(0))
                .andExpect(jsonPath("$.available").value(false));

        mockMvc.perform(get("/api/v1/catalog/offers/{offerId}", offerId))
                .andExpect(jsonPath("$.priceArs").value(270000))
                .andExpect(jsonPath("$.stock").value(0));
    }

    @Test
    void rejectsUpdateFromAnotherSeller() throws Exception {
        String offerId = createOffer("seller-9", 250000, 4);

        mockMvc.perform(put("/api/v1/catalog/offers/{offerId}", offerId)
                        .header("X-Internal-Api-Key", internalApiKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sellerId":"seller-10","priceArs":270000,"stock":1}"""))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/catalog/offers/{offerId}", offerId))
                .andExpect(jsonPath("$.priceArs").value(250000));
    }

    @Test
    void rejectsUpdateForUnknownOffer() throws Exception {
        mockMvc.perform(put("/api/v1/catalog/offers/no-existe")
                        .header("X-Internal-Api-Key", internalApiKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sellerId":"seller-9","priceArs":270000,"stock":1}"""))
                .andExpect(status().isNotFound());
    }

    @Test
    void listsOffersBySeller() throws Exception {
        createOffer("seller-9", 250000, 4);
        Product gpu = new Product("gpu-1", "RTX 5070", "GPU", Map.of("brand", "NVIDIA"));
        gpu.addOffer(new Offer("offer-gpu", "seller-9", true, true, new BigDecimal("900000"), 2));
        products.save(gpu);
        Product ram = new Product("ram-1", "Fury 32GB", "RAM", Map.of("brand", "Kingston"));
        ram.addOffer(new Offer("offer-ram", "seller-10", true, true, new BigDecimal("120000"), 5));
        products.save(ram);

        mockMvc.perform(get("/api/v1/catalog/sellers/{sellerId}/offers", "seller-9")
                        .header("X-Internal-Api-Key", internalApiKey))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].sellerId").value("seller-9"))
                .andExpect(jsonPath("$[1].sellerId").value("seller-9"));
    }

    @Test
    void rejectsInternalOfferCallsWithoutKey() throws Exception {
        mockMvc.perform(post("/api/v1/catalog/offers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(offerJson("seller-9", 250000, 1)))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(put("/api/v1/catalog/offers/no-existe")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sellerId":"seller-9","priceArs":270000,"stock":1}"""))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/v1/catalog/sellers/seller-9/offers"))
                .andExpect(status().isUnauthorized());
    }

    private String createOffer(String sellerId, long price, int stock) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/catalog/offers")
                        .header("X-Internal-Api-Key", internalApiKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(offerJson(sellerId, price, stock)))
                .andExpect(status().isCreated())
                .andReturn();
        java.util.regex.Matcher matcher = java.util.regex.Pattern
                .compile("\"offerId\":\"([^\"]+)\"")
                .matcher(result.getResponse().getContentAsString());
        if (!matcher.find()) {
            throw new IllegalStateException("respuesta sin offerId");
        }
        return matcher.group(1);
    }

    private String offerJson(String sellerId, long price, int stock) {
        return """
                {"productId":"cpu-1","sellerId":"%s","priceArs":%d,"stock":%d}"""
                .formatted(sellerId, price, stock);
    }
}
