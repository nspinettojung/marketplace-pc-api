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

import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class CatalogDetailIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired ProductRepository products;

    @BeforeEach
    void clearData() {
        products.deleteAll();
    }

    @Test
    void returnsFullSpecsAndAvailableOffersWithArsPriceSellerAndStock() throws Exception {
        Product product = new Product("cpu-881", "Ryzen 7 9800X3D", "CPU",
                Map.of("socket", "AM5", "tdp_watts", "120"));
        product.addOffer(new Offer("offer-1", "seller-1", true, true, new BigDecimal("489990"), 3));
        product.addOffer(new Offer("offer-2", "seller-2", true, true, new BigDecimal("499990"), 1));
        products.save(product);

        mockMvc.perform(get("/api/v1/catalog/components/cpu-881"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("cpu-881"))
                .andExpect(jsonPath("$.name").value("Ryzen 7 9800X3D"))
                .andExpect(jsonPath("$.specifications.socket").value("AM5"))
                .andExpect(jsonPath("$.specifications.tdp_watts").value("120"))
                .andExpect(jsonPath("$.offers.length()").value(2))
                .andExpect(jsonPath("$.offers[?(@.sellerId == 'seller-1')].priceArs").value(contains(489990.0)))
                .andExpect(jsonPath("$.offers[?(@.sellerId == 'seller-1')].stock").value(contains(3)))
                .andExpect(jsonPath("$.offers[?(@.sellerId == 'seller-2')].priceArs").value(contains(499990.0)));
    }

    @Test
    void doesNotReturnUnavailableOffersInDetail() throws Exception {
        Product product = new Product("cpu-881", "Ryzen 7 9800X3D", "CPU", Map.of("socket", "AM5"));
        product.addOffer(new Offer("o-inactive", "seller-1", true, false, new BigDecimal("100000"), 5));
        product.addOffer(new Offer("o-active", "seller-2", true, true, new BigDecimal("489990"), 2));
        products.save(product);

        mockMvc.perform(get("/api/v1/catalog/components/cpu-881"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.offers.length()").value(1))
                .andExpect(jsonPath("$.offers[0].sellerId").value("seller-2"))
                .andExpect(jsonPath("$.offers[0].priceArs").value(489990.0));
    }

    @Test
    void returnsNotFoundForUnknownComponent() throws Exception {
        mockMvc.perform(get("/api/v1/catalog/components/does-not-exist"))
                .andExpect(status().isNotFound());
    }
}
