package com.marketplace.review.api;

import com.marketplace.review.order.OrderClient;
import com.marketplace.review.order.VerifiedPurchase;
import com.marketplace.review.repository.ReviewRepository;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "spring.main.allow-bean-definition-overriding=true")
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "jwt.secret=clave-de-desarrollo-para-firmar-jwt-cambiar-en-produccion-1234567890",
        "internal.api-key=clave-interna-para-desarrollo-1234567890",
        "order.base-url=http://localhost:8083"
})
class ReviewFlowIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired ReviewRepository reviews;
    @Autowired FakeOrderClient orders;

    @BeforeEach
    void reset() {
        reviews.deleteAll();
        orders.reset();
    }

    @TestConfiguration
    static class TestConfig {
        @Bean
        @Primary
        FakeOrderClient fakeOrderClient() {
            return new FakeOrderClient();
        }
    }

    static class FakeOrderClient implements OrderClient {
        boolean verified = true;
        String orderId = "order-1";
        String subOrderId = "sub-1";
        int calls;

        @Override
        public VerifiedPurchase verifiedPurchase(String buyerEmail, String productId) {
            calls++;
            return new VerifiedPurchase(verified, orderId, subOrderId);
        }

        void reset() {
            verified = true;
            orderId = "order-1";
            subOrderId = "sub-1";
            calls = 0;
        }
    }

    @Test
    void createsReviewForVerifiedPurchase() throws Exception {
        mockMvc.perform(post("/api/v1/reviews")
                        .header("Authorization", "Bearer " + token("ana@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"productId":"cpu-1","rating":5,"comment":"Excelente CPU"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.productId").value("cpu-1"))
                .andExpect(jsonPath("$.rating").value(5))
                .andExpect(jsonPath("$.comment").value("Excelente CPU"));

        assertEquals(1, reviews.count());
        assertEquals(1, orders.calls);
    }

    @Test
    void rejectsReviewWithoutVerifiedPurchase() throws Exception {
        orders.verified = false;

        mockMvc.perform(post("/api/v1/reviews")
                        .header("Authorization", "Bearer " + token("ana@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"productId":"cpu-1","rating":4,"comment":"Bien"}
                                """))
                .andExpect(status().isForbidden());

        assertEquals(0, reviews.count());
    }

    @Test
    void rejectsDuplicateReviewForSameBuyerAndProduct() throws Exception {
        createReview("ana@example.com", "cpu-1", 5, "Primera");

        mockMvc.perform(post("/api/v1/reviews")
                        .header("Authorization", "Bearer " + token("ana@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"productId":"cpu-1","rating":3,"comment":"Otra"}
                                """))
                .andExpect(status().isConflict());

        assertEquals(1, reviews.count());
    }

    @Test
    void rejectsInvalidRating() throws Exception {
        mockMvc.perform(post("/api/v1/reviews")
                        .header("Authorization", "Bearer " + token("ana@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"productId":"cpu-1","rating":6,"comment":"Mal"}
                                """))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/reviews")
                        .header("Authorization", "Bearer " + token("ana@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":\"" + "p".repeat(129)
                                + "\",\"rating\":5,\"comment\":\"Bien\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsInvalidBearerEvenOnPublicList() throws Exception {
        mockMvc.perform(get("/api/v1/reviews/products/cpu-1")
                        .header("Authorization", "Bearer no-es-un-jwt"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("se requiere autenticación"));
    }

    @Test
    void listsProductReviewsWithAverageAndPagination() throws Exception {
        createReview("ana@example.com", "cpu-1", 5, "Excelente");
        createReview("beto@example.com", "cpu-1", 3, "Aceptable");
        createReview("carla@example.com", "cpu-1", 4, "Buena");

        mockMvc.perform(get("/api/v1/reviews/products/cpu-1").param("page", "0").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.averageRating").value(4.0));

        mockMvc.perform(get("/api/v1/reviews/products/cpu-1").param("page", "1").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.total").value(3));
    }

    @Test
    void listsOwnReviews() throws Exception {
        createReview("ana@example.com", "cpu-1", 5, "Bien");
        createReview("beto@example.com", "cpu-2", 2, "Mal");

        mockMvc.perform(get("/api/v1/reviews/me")
                        .header("Authorization", "Bearer " + token("ana@example.com")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].productId").value("cpu-1"))
                .andExpect(jsonPath("$.total").value(1));
    }

    @Test
    void requiresAuthenticationForCreateAndOwnList() throws Exception {
        mockMvc.perform(post("/api/v1/reviews")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"productId":"cpu-1","rating":5,"comment":"x"}
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value("se requiere autenticación"));

        mockMvc.perform(get("/api/v1/reviews/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    private void createReview(String email, String productId, int rating, String comment) throws Exception {
        mockMvc.perform(post("/api/v1/reviews")
                        .header("Authorization", "Bearer " + token(email))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"productId":"%s","rating":%d,"comment":"%s"}
                                """.formatted(productId, rating, comment)))
                .andExpect(status().isCreated());
    }

    private String token(String email) {
        SecretKey key = Keys.hmacShaKeyFor(
                "clave-de-desarrollo-para-firmar-jwt-cambiar-en-produccion-1234567890"
                        .getBytes(StandardCharsets.UTF_8));
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(email)
                .claim("role", "BUYER")
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(3600)))
                .signWith(key)
                .compact();
    }
}
