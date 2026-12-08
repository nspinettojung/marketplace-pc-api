package com.marketplace.catalog.api;

import com.marketplace.catalog.domain.Offer;
import com.marketplace.catalog.model.Product;
import com.marketplace.catalog.repository.ProductRepository;
import com.marketplace.catalog.repository.StockDecrementRepository;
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

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class CatalogStockDecrementIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired ProductRepository products;
    @Autowired StockDecrementRepository decrements;
    @Value("${internal.api-key}") String internalApiKey;

    @BeforeEach
    void setUp() {
        decrements.deleteAll();
        products.deleteAll();
        Product cpu = new Product("cpu-1", "Ryzen 5 7600", "CPU", Map.of("socket", "AM5"));
        cpu.addOffer(new Offer("offer-cpu-1", "seller-1", true, true, new BigDecimal("250000"), 5));
        products.save(cpu);
        Product ram = new Product("ram-1", "Fury 32GB", "RAM", Map.of("brand", "Kingston"));
        ram.addOffer(new Offer("offer-ram-1", "seller-2", true, true, new BigDecimal("120000"), 4));
        products.save(ram);
    }

    @Test
    void decreasesAllItemsAtomically() throws Exception {
        mockMvc.perform(post("/api/v1/catalog/offers/stock/decrease")
                        .header("X-Internal-Api-Key", internalApiKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(batch("op-1", "offer-cpu-1", 2, "offer-ram-1", 3)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].offerId").value("offer-cpu-1"))
                .andExpect(jsonPath("$[0].stock").value(3))
                .andExpect(jsonPath("$[1].offerId").value("offer-ram-1"))
                .andExpect(jsonPath("$[1].stock").value(1));

        assertStock("offer-cpu-1", 3);
        assertStock("offer-ram-1", 1);
    }

    @Test
    void replayingSameOperationDoesNotDecreaseAgain() throws Exception {
        String body = batch("op-2", "offer-cpu-1", 2, "offer-ram-1", 1);

        mockMvc.perform(post("/api/v1/catalog/offers/stock/decrease")
                        .header("X-Internal-Api-Key", internalApiKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));

        mockMvc.perform(post("/api/v1/catalog/offers/stock/decrease")
                        .header("X-Internal-Api-Key", internalApiKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        assertStock("offer-cpu-1", 3);
        assertStock("offer-ram-1", 3);
    }

    @Test
    void doesNotPartiallyDecrementWhenOneItemLacksStock() throws Exception {
        mockMvc.perform(post("/api/v1/catalog/offers/stock/decrease")
                        .header("X-Internal-Api-Key", internalApiKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(batch("op-3", "offer-cpu-1", 2, "offer-ram-1", 5)))
                .andExpect(status().isConflict());

        assertStock("offer-cpu-1", 5);
        assertStock("offer-ram-1", 4);
        org.junit.jupiter.api.Assertions.assertEquals(0, decrements.count());
    }

    @Test
    void rejectsInvalidBatch() throws Exception {
        mockMvc.perform(post("/api/v1/catalog/offers/stock/decrease")
                        .header("X-Internal-Api-Key", internalApiKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"operationId":"op-4","items":[]}"""))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/catalog/offers/stock/decrease")
                        .header("X-Internal-Api-Key", internalApiKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"operationId":" ","items":[{"offerId":"offer-cpu-1","quantity":1}]}"""))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/catalog/offers/stock/decrease")
                        .header("X-Internal-Api-Key", internalApiKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"operationId":"op-5","items":[
                                  {"offerId":"offer-cpu-1","quantity":1},
                                  {"offerId":"offer-cpu-1","quantity":1}]}"""))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/catalog/offers/stock/decrease")
                        .header("X-Internal-Api-Key", internalApiKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"operationId":"op con espacios","items":[
                                  {"offerId":"offer-cpu-1","quantity":1}]}"""))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/catalog/offers/stock/decrease")
                        .header("X-Internal-Api-Key", internalApiKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(batch("op-7", "offer-cpu-1", 1000)))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/catalog/offers/stock/decrease")
                        .header("X-Internal-Api-Key", internalApiKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(batch("op-8", "offer cpu 1", 1)))
                .andExpect(status().isBadRequest());

        assertStock("offer-cpu-1", 5);
    }

    @Test
    void rejectsBatchWithoutInternalKey() throws Exception {
        mockMvc.perform(post("/api/v1/catalog/offers/stock/decrease")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(batch("op-6", "offer-cpu-1", 1)))
                .andExpect(status().isUnauthorized());

        assertStock("offer-cpu-1", 5);
    }

    private void assertStock(String offerId, int expected) {
        int stock = products.findAll().stream()
                .flatMap(product -> product.getOffers().stream())
                .filter(offer -> offer.id().equals(offerId))
                .mapToInt(Offer::stock)
                .findFirst()
                .orElseThrow();
        org.junit.jupiter.api.Assertions.assertEquals(expected, stock);
    }

    private String batch(String operationId, Object... offerIdQuantityPairs) {
        StringBuilder items = new StringBuilder();
        for (int index = 0; index < offerIdQuantityPairs.length; index += 2) {
            if (index > 0) {
                items.append(',');
            }
            items.append("""
                    {"offerId":"%s","quantity":%s}"""
                    .formatted(offerIdQuantityPairs[index], offerIdQuantityPairs[index + 1]));
        }
        return """
                {"operationId":"%s","items":[%s]}""".formatted(operationId, items);
    }
}
