package com.marketplace.backoffice.api;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import com.marketplace.backoffice.invoice.InvoiceClient;
import com.marketplace.backoffice.invoice.InvoiceSnapshot;
import com.marketplace.backoffice.order.OrderClient;
import com.marketplace.backoffice.order.OrderSnapshot;
import com.marketplace.backoffice.seller.SellerClient;
import com.marketplace.backoffice.seller.SellerSnapshot;
import com.marketplace.backoffice.settlement.SettlementClient;
import com.marketplace.backoffice.settlement.SettlementSnapshot;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.web.client.RestClient;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class BackofficeRbacIntegrationTest {

    private static final String KEY = "clave-interna-para-desarrollo-1234567890";
    private static final String PATH = "/api/v1/backoffice/reports/summary";

    @LocalServerPort int port;
    @Value("${jwt.secret}") String jwtSecret;

    RestClient http;

    @TestConfiguration
    static class Fakes {

        @Bean @Primary OrderClient orderClient() {
            return new OrderClient() {
                @Override
                public List<OrderSnapshot> report(Instant from, Instant to) {
                    return List.of();
                }
            };
        }

        @Bean @Primary InvoiceClient invoiceClient() {
            return new InvoiceClient() {
                @Override
                public List<InvoiceSnapshot> report(Instant from, Instant to, String type) {
                    return List.of();
                }
            };
        }

        @Bean @Primary SellerClient sellerClient() {
            return new SellerClient() {
                @Override
                public List<SellerSnapshot> byIds(java.util.Collection<String> ids) {
                    return List.of();
                }
            };
        }

        @Bean @Primary SettlementClient settlementClient() {
            return new SettlementClient() {
                @Override
                public SettlementSnapshot settlement(Instant from, Instant to) {
                    return new SettlementSnapshot(15, List.of(), java.math.BigDecimal.ZERO);
                }
            };
        }
    }

    @BeforeEach
    void setUp() {
        http = RestClient.builder().baseUrl("http://localhost:" + port).build();
    }

    @Test
    void authorizesAdminSupportAndInternalKey() {
        assertEquals(200, status(null, KEY));
        assertEquals(200, status("Bearer " + token("admin@example.com", "ADMIN"), null));
        assertEquals(200, status("Bearer " + token("soporte@example.com", "SUPPORT"), null));
        assertEquals(200, status("Bearer " + legacyToken("admin@example.com", "ADMIN"), null));
    }

    @Test
    void rejectsOtherRolesAndInvalidTokens() {
        assertEquals(401, status(null, null));
        assertEquals(401, status(null, "otra-clave"));
        assertEquals(401, status("Bearer token-invalido", KEY));
        assertEquals(403, status("Bearer " + token("ana@example.com", "BUYER"), null));
        assertEquals(403, status("Bearer " + token("ana@example.com", "SELLER"), null));
        assertEquals(403, status("Bearer " + legacyToken("ana@example.com", "BUYER"), null));
    }

    private int status(String authorization, String apiKey) {
        return http.get().uri(PATH)
                .headers(headers -> {
                    if (authorization != null) {
                        headers.set(HttpHeaders.AUTHORIZATION, authorization);
                    }
                    if (apiKey != null) {
                        headers.set("X-Internal-Api-Key", apiKey);
                    }
                })
                .exchange((request, response) -> response.getStatusCode().value());
    }

    private String token(String email, String role) {
        SecretKey key = Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8));
        return Jwts.builder()
                .subject(email)
                .claim("role", role)
                .claim("roles", List.of(role))
                .signWith(key)
                .compact();
    }

    private String legacyToken(String email, String role) {
        SecretKey key = Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8));
        return Jwts.builder()
                .subject(email)
                .claim("role", role)
                .signWith(key)
                .compact();
    }
}
