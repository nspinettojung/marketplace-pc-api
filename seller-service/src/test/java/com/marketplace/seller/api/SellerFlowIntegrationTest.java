package com.marketplace.seller.api;

import com.marketplace.seller.catalog.CatalogClient;
import com.marketplace.seller.catalog.CatalogException;
import com.marketplace.seller.identity.IdentityRoleClient;
import com.marketplace.seller.repository.SellerRepository;
import com.marketplace.seller.security.JwtService;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

import javax.crypto.SecretKey;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SellerFlowIntegrationTest {

    private static final String KEY = "clave-interna-para-desarrollo-1234567890";

    @LocalServerPort int port;

    @Autowired FakeCatalog catalog;
    @Autowired FakeIdentity identity;
    @Autowired SellerRepository sellers;
    @Autowired JwtService jwt;
    @Value("${jwt.secret}") String jwtSecret;

    RestClient http;

    @TestConfiguration
    static class Fakes {

        @Bean
        @Primary
        FakeCatalog catalogClient() {
            return new FakeCatalog();
        }

        @Bean
        @Primary
        FakeIdentity identityRoleClient() {
            return new FakeIdentity();
        }
    }

    static class FakeIdentity implements IdentityRoleClient {

        record Assignment(String email, String role) {
        }

        private final List<Assignment> assignments = new ArrayList<>();
        private RuntimeException failure;

        @Override
        public void assignRole(String email, String role) {
            if (failure != null) {
                throw failure;
            }
            assignments.add(new Assignment(email, role));
        }

        void failWith(int status) {
            this.failure = new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.valueOf(status), "identity no disponible");
        }

        void reset() {
            assignments.clear();
            failure = null;
        }
    }

    static class FakeCatalog implements CatalogClient {

        record CreateCall(String sellerId, String productId, BigDecimal priceArs, int stock) {
        }

        record UpdateCall(String sellerId, String offerId, BigDecimal priceArs, int stock) {
        }

        private final List<CreateCall> creates = new ArrayList<>();
        private final List<UpdateCall> updates = new ArrayList<>();
        private final Map<String, OfferSnapshot> offers = new LinkedHashMap<>();
        private RuntimeException failure;
        private int sequence;

        @Override
        public OfferSnapshot createOffer(String sellerId, String productId, BigDecimal priceArs, int stock) {
            if (failure != null) {
                throw failure;
            }
            OfferSnapshot snapshot = new OfferSnapshot("offer-" + (++sequence), productId,
                    "producto", sellerId, priceArs, stock, stock > 0);
            offers.put(snapshot.offerId(), snapshot);
            creates.add(new CreateCall(sellerId, productId, priceArs, stock));
            return snapshot;
        }

        @Override
        public OfferSnapshot updateOffer(String sellerId, String offerId, BigDecimal priceArs, int stock) {
            if (failure != null) {
                throw failure;
            }
            OfferSnapshot previous = offers.get(offerId);
            OfferSnapshot updated = new OfferSnapshot(offerId,
                    previous == null ? "producto" : previous.productId(),
                    previous == null ? "producto" : previous.name(),
                    sellerId, priceArs, stock, stock > 0);
            offers.put(offerId, updated);
            updates.add(new UpdateCall(sellerId, offerId, priceArs, stock));
            return updated;
        }

        @Override
        public List<OfferSnapshot> offersBySeller(String sellerId) {
            if (failure != null) {
                throw failure;
            }
            return offers.values().stream()
                    .filter(offer -> offer.sellerId().equals(sellerId))
                    .toList();
        }

        void failWith(int status) {
            this.failure = new CatalogException(status, "falla del catálogo");
        }

        void reset() {
            creates.clear();
            updates.clear();
            offers.clear();
            failure = null;
            sequence = 0;
        }
    }

    @BeforeEach
    void setUp() {
        http = RestClient.builder().baseUrl("http://localhost:" + port).build();
        sellers.deleteAll();
        catalog.reset();
        identity.reset();
    }

    @Test
    void createsSellerProfileAsPending() {
        RawResponse response = createSeller("ana@example.com", "Ana Repuestos SA", "20123456789");

        assertEquals(201, response.status());
        assertTrue(response.body().contains("\"status\":\"PENDING\""));
        assertTrue(response.body().contains("\"email\":\"ana@example.com\""));
        assertEquals(1, sellers.count());
    }

    @Test
    void rejectsDuplicateSeller() {
        assertEquals(201, createSeller("ana@example.com", "Ana SA", "20123456789").status());

        RawResponse sameEmail = createSeller("ana@example.com", "Otra SA", "20999999999");
        RawResponse sameCuit = createSeller("beto@example.com", "Beto SA", "20123456789");

        assertEquals(409, sameEmail.status());
        assertEquals(409, sameCuit.status());
        assertEquals(1, sellers.count());
    }

    @Test
    void rejectsInvalidSellerData() {
        assertEquals(400, createSeller("ana@example.com", "Ana SA", "123").status());
        assertEquals(400, createSeller("ana@example.com", " ", "20123456789").status());
        assertEquals(400, createSeller("ana@example.com", "A".repeat(201), "20123456789").status());
        assertEquals(0, sellers.count());
    }

    @Test
    void getsOwnProfile() {
        createSeller("ana@example.com", "Ana SA", "20123456789");

        RawResponse response = get("/api/v1/sellers/me", token("ana@example.com"));

        assertEquals(200, response.status());
        assertTrue(response.body().contains("\"legalName\":\"Ana SA\""));
        assertTrue(response.body().contains("\"cuit\":\"20123456789\""));
    }

    @Test
    void returnsNotFoundWithoutProfile() {
        assertEquals(404, get("/api/v1/sellers/me", token("nadie@example.com")).status());
    }

    @Test
    void approvesSellerAsAdminAndAssignsSellerRole() {
        String sellerId = sellerId(createSeller("ana@example.com", "Ana SA", "20123456789"));
        String admin = token("admin@example.com", "ADMIN");

        RawResponse first = post("/api/v1/sellers/{id}/approve", sellerId, admin, null, null);
        RawResponse second = post("/api/v1/sellers/{id}/approve", sellerId, admin, null, null);

        assertEquals(200, first.status());
        assertTrue(first.body().contains("\"status\":\"APPROVED\""));
        assertEquals(200, second.status());
        assertTrue(second.body().contains("\"status\":\"APPROVED\""));
        // La asignación de rol se hace una sola vez, en la transición a APPROVED.
        assertEquals(List.of(new FakeIdentity.Assignment("ana@example.com", "SELLER")),
                identity.assignments);
    }

    @Test
    void rejectsApprovalByRoleMatrixAndRollsBackIfIdentityFails() {
        String sellerId = sellerId(createSeller("ana@example.com", "Ana SA", "20123456789"));

        assertEquals(401, post("/api/v1/sellers/{id}/approve", sellerId, null, null, null).status());
        assertEquals(403, post("/api/v1/sellers/{id}/approve", sellerId,
                token("ana@example.com"), null, null).status());
        assertEquals(403, post("/api/v1/sellers/{id}/approve", sellerId,
                token("soporte@example.com", "SUPPORT"), null, null).status());
        assertEquals(404, post("/api/v1/sellers/{id}/approve", "no-existe",
                token("admin@example.com", "ADMIN"), null, null).status());
        assertTrue(get("/api/v1/sellers/me", token("ana@example.com")).body()
                .contains("\"status\":\"PENDING\""));
        assertTrue(identity.assignments.isEmpty());

        identity.failWith(502);
        assertEquals(502, post("/api/v1/sellers/{id}/approve", sellerId,
                token("admin@example.com", "ADMIN"), null, null).status());
        assertTrue(get("/api/v1/sellers/me", token("ana@example.com")).body()
                .contains("\"status\":\"PENDING\""));
    }

    @Test
    void getsSellerFiscalDataInternallyWithValidKey() {
        String sellerId = sellerId(createSeller("ana@example.com", "Ana SA", "20123456789"));

        RawResponse response = getInternal("/api/v1/sellers/internal/" + sellerId, KEY);

        assertEquals(200, response.status());
        assertTrue(response.body().contains("\"legalName\":\"Ana SA\""));
        assertTrue(response.body().contains("\"cuit\":\"20123456789\""));
        assertEquals(401, getInternal("/api/v1/sellers/internal/" + sellerId, null).status());
        assertEquals(401, getInternal("/api/v1/sellers/internal/" + sellerId, "otra-clave").status());
        assertEquals(404, getInternal("/api/v1/sellers/internal/no-existe", KEY).status());
    }

    @Test
    void listsSellerFiscalDataInBatchInternally() {
        String first = sellerId(createSeller("ana@example.com", "Ana SA", "20123456789"));
        String second = sellerId(createSeller("bruno@example.com", "Bruno SRL", "20987654321"));

        RawResponse response = getInternal(
                "/api/v1/sellers/internal?ids=" + first + "," + second + ",no-existe", KEY);

        assertEquals(200, response.status());
        assertTrue(response.body().contains("\"legalName\":\"Ana SA\""));
        assertTrue(response.body().contains("\"legalName\":\"Bruno SRL\""));
        assertEquals(401, getInternal("/api/v1/sellers/internal?ids=" + first, null).status());
        assertEquals(401, getInternal("/api/v1/sellers/internal?ids=" + first, "otra-clave").status());
        assertEquals(400, getInternal("/api/v1/sellers/internal?ids=", KEY).status());
    }

    @Test
    void doesNotPublishOfferWhilePending() {
        createSeller("ana@example.com", "Ana SA", "20123456789");

        RawResponse response = publish("ana@example.com", "cpu-881", 250000, 2);

        assertEquals(409, response.status());
        assertTrue(catalog.creates.isEmpty());
    }

    @Test
    void publishesOfferWhenApproved() {
        String sellerId = approvedSeller("ana@example.com");

        RawResponse response = publish("ana@example.com", "cpu-881", 250000, 2);

        assertEquals(201, response.status());
        assertTrue(response.body().contains("\"offerId\":\"offer-1\""));
        assertTrue(response.body().contains("\"sellerId\":\"" + sellerId + "\""));
        assertEquals(1, catalog.creates.size());
        assertEquals(new BigDecimal("250000"), catalog.creates.get(0).priceArs());
        assertEquals(2, catalog.creates.get(0).stock());
        assertEquals("cpu-881", catalog.creates.get(0).productId());
    }

    @Test
    void rejectsInvalidOfferData() {
        approvedSeller("ana@example.com");

        assertEquals(400, publish("ana@example.com", "cpu-881", 0, 1).status());
        assertEquals(400, publish("ana@example.com", "cpu-881", 250000, -1).status());
        assertEquals(400, publish("ana@example.com", " ", 250000, 1).status());
        assertEquals(400, publish("ana@example.com", "cpu 881", 250000, 1).status());
        assertEquals(400, publish("ana@example.com", "cpu-881", 1_000_000_000, 1).status());
        assertEquals(400, publish("ana@example.com", "cpu-881", 250000, 1_000_001).status());
        assertTrue(catalog.creates.isEmpty());
    }

    @Test
    void mapsCatalogConflictsWhenPublishing() {
        approvedSeller("ana@example.com");

        catalog.failWith(409);
        assertEquals(409, publish("ana@example.com", "cpu-881", 250000, 1).status());

        catalog.reset();
        catalog.failWith(404);
        assertEquals(404, publish("ana@example.com", "no-existe", 250000, 1).status());
    }

    @Test
    void updatesOwnOffer() {
        String sellerId = approvedSeller("ana@example.com");
        publish("ana@example.com", "cpu-881", 250000, 2);

        RawResponse response = put("/api/v1/sellers/me/offers/offer-1",
                token("ana@example.com"), """
                        {"priceArs":270000,"stock":5}""");

        assertEquals(200, response.status());
        assertTrue(response.body().contains("\"priceArs\":270000"));
        assertTrue(response.body().contains("\"stock\":5"));
        assertEquals(1, catalog.updates.size());
        assertEquals(new FakeCatalog.UpdateCall(sellerId, "offer-1",
                new BigDecimal("270000"), 5), catalog.updates.get(0));
    }

    @Test
    void mapsCatalogForbiddenWhenUpdating() {
        approvedSeller("ana@example.com");

        catalog.failWith(403);
        RawResponse response = put("/api/v1/sellers/me/offers/offer-ajena",
                token("ana@example.com"), """
                        {"priceArs":270000,"stock":5}""");

        assertEquals(403, response.status());
    }

    @Test
    void listsOwnOffers() {
        approvedSeller("ana@example.com");
        publish("ana@example.com", "cpu-881", 250000, 2);
        publish("ana@example.com", "gpu-201", 900000, 1);

        RawResponse response = get("/api/v1/sellers/me/offers", token("ana@example.com"));

        assertEquals(200, response.status());
        assertTrue(response.body().contains("\"offer-1\""));
        assertTrue(response.body().contains("\"offer-2\""));
    }

    @Test
    void requiresAuthentication() {
        assertEquals(401, raw("POST", "/api/v1/sellers", null,
                "{\"legalName\":\"Ana SA\",\"cuit\":\"20123456789\"}").status());
        assertEquals(401, get("/api/v1/sellers/me", null).status());
        assertEquals(401, get("/api/v1/sellers/me/offers", null).status());
        assertEquals(401, put("/api/v1/sellers/me/offers/offer-1", null,
                "{\"priceArs\":270000,\"stock\":5}").status());
    }

    @Test
    void isolatesSellersByEmail() {
        createSeller("ana@example.com", "Ana SA", "20123456789");

        assertEquals(404, get("/api/v1/sellers/me", token("beto@example.com")).status());
        assertEquals(404, publish("beto@example.com", "cpu-881", 250000, 1).status());
        assertTrue(catalog.creates.isEmpty());
    }

    private String approvedSeller(String email) {
        RawResponse created = createSeller(email, "Vendedor SA", "20123456789");
        String sellerId = sellerId(created);
        assertEquals(200, post("/api/v1/sellers/{id}/approve", sellerId,
                token("admin@example.com", "ADMIN"), null, null).status());
        return sellerId;
    }

    private RawResponse createSeller(String email, String legalName, String cuit) {
        return raw("POST", "/api/v1/sellers", token(email),
                """
                        {"legalName":"%s","cuit":"%s"}""".formatted(legalName, cuit));
    }

    private RawResponse publish(String email, String productId, long priceArs, int stock) {
        return post("/api/v1/sellers/me/offers", null, token(email),
                null, """
                        {"productId":"%s","priceArs":%d,"stock":%d}"""
                        .formatted(productId, priceArs, stock));
    }

    private String sellerId(RawResponse response) {
        Matcher matcher = Pattern.compile("\"id\":\"([^\"]+)\"").matcher(response.body());
        if (!matcher.find()) {
            throw new IllegalStateException("respuesta sin id de vendedor");
        }
        return matcher.group(1);
    }

    private String token(String email) {
        return token(email, "BUYER");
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

    private RawResponse get(String path, String token) {
        return raw("GET", path, token, null);
    }

    private RawResponse getInternal(String path, String key) {
        return raw("GET", path, null, null, key == null ? null : Map.of("X-Internal-Api-Key", key));
    }

    private RawResponse post(String path, String pathVariable, String token, String key, String body) {
        String resolved = pathVariable == null ? path : path.replace("{id}", pathVariable);
        return raw("POST", resolved, token, body, key == null ? null : Map.of("X-Internal-Api-Key", key));
    }

    private RawResponse put(String path, String token, String body) {
        return raw("PUT", path, token, body);
    }

    private RawResponse raw(String method, String path, String token, String body) {
        return raw(method, path, token, body, null);
    }

    private RawResponse raw(String method, String path, String token, String body,
                            Map<String, String> headers) {
        RestClient.RequestHeadersSpec<?> spec = switch (method) {
            case "POST" -> http.post().uri(path);
            case "PUT" -> http.put().uri(path);
            default -> http.get().uri(path);
        };
        if (token != null) {
            spec = spec.header("Authorization", "Bearer " + token);
        }
        if (headers != null) {
            for (Map.Entry<String, String> header : headers.entrySet()) {
                spec = spec.header(header.getKey(), header.getValue());
            }
        }
        if (body != null) {
            spec = ((RestClient.RequestBodySpec) spec)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body);
        }
        return spec.exchange((request, response) -> new RawResponse(
                response.getStatusCode().value(),
                new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8)));
    }

    record RawResponse(int status, String body) {
    }
}
