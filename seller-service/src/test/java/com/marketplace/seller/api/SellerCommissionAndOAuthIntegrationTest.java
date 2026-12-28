package com.marketplace.seller.api;

import com.marketplace.seller.mp.MercadoPagoAuthClient;
import com.marketplace.seller.repository.SellerConnectionRepository;
import com.marketplace.seller.repository.SellerRepository;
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
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SellerCommissionAndOAuthIntegrationTest {

    private static final String KEY = "clave-interna-para-desarrollo-1234567890";

    @LocalServerPort int port;
    @Value("${jwt.secret}") String jwtSecret;

    @Autowired FakeAuth auth;
    @Autowired SellerRepository sellers;
    @Autowired SellerConnectionRepository connections;

    RestClient http;

    @TestConfiguration
    static class Fakes {

        @Bean
        @Primary
        FakeAuth fakeAuth() {
            return new FakeAuth();
        }
    }

    static class FakeAuth implements MercadoPagoAuthClient {

        final List<String> states = new ArrayList<>();
        RuntimeException failure;

        @Override
        public String authorizeUrl(String state) {
            states.add(state);
            return "https://auth.example.com/authorize?state=" + state;
        }

        @Override
        public TokenResult exchangeCode(String code) {
            if (failure != null) {
                throw failure;
            }
            return new TokenResult("token-" + code, "mp-" + code);
        }

        void reset() {
            states.clear();
            failure = null;
        }
    }

    @BeforeEach
    void setUp() {
        http = RestClient.builder().baseUrl("http://localhost:" + port).build();
        connections.deleteAll();
        sellers.deleteAll();
        auth.reset();
    }

    @Test
    void resolvesCommissionPrecedenceSellerThenCategoryThenGlobal() {
        String sellerId = createSeller("ana@example.com", "20123456789");

        RawResponse gpu = internalCommission(sellerId, "GPU", KEY);
        assertEquals(200, gpu.status());
        assertEquals(0, decimal(gpu.body(), "commissionRate")
                .compareTo(new BigDecimal("0.0400")));
        assertEquals("CATEGORY", text(gpu.body(), "source"));
        assertEquals("UNLINKED", text(gpu.body(), "connectionStatus"));

        RawResponse other = internalCommission(sellerId, "OTROS", KEY);
        assertEquals(0, decimal(other.body(), "commissionRate")
                .compareTo(new BigDecimal("0.0500")));
        assertEquals("GLOBAL", text(other.body(), "source"));

        assertEquals(200, put("/api/v1/sellers/me/commission", token("ana@example.com"),
                "{\"commissionRate\":0.03}").status());
        RawResponse overridden = internalCommission(sellerId, "GPU", KEY);
        assertEquals(0, decimal(overridden.body(), "commissionRate")
                .compareTo(new BigDecimal("0.0300")));
        assertEquals("SELLER", text(overridden.body(), "source"));
        assertEquals(0, new BigDecimal("0.0300").compareTo(
                sellers.findByEmail("ana@example.com").orElseThrow().getCommissionRate()));
    }

    @Test
    void rejectsInvalidCommissionRates() {
        createSeller("ana@example.com", "20123456789");
        String token = token("ana@example.com");
        assertEquals(400, put("/api/v1/sellers/me/commission", token,
                "{\"commissionRate\":-0.01}").status());
        assertEquals(400, put("/api/v1/sellers/me/commission", token,
                "{\"commissionRate\":1.5}").status());
        assertEquals(400, put("/api/v1/sellers/me/commission", token,
                "{\"commissionRate\":null}").status());
    }

    @Test
    void linksMercadoPagoAccountThroughOAuthCallback() {
        String sellerId = createSeller("ana@example.com", "20123456789");
        String token = token("ana@example.com");

        RawResponse authorize = raw("POST", "/api/v1/sellers/me/mercadopago/authorize",
                token, null);
        assertEquals(200, authorize.status());
        String state = text(authorize.body(), "authorizationUrl").split("state=")[1];
        assertEquals(List.of(state), auth.states);
        assertEquals(1, connections.count());

        RawResponse callback = raw("GET",
                "/api/v1/sellers/me/mercadopago/callback?state=" + state + "&code=cuenta-ana",
                null, null);
        assertEquals(200, callback.status());
        assertEquals("mp-cuenta-ana", text(callback.body(), "mpUserId"));

        RawResponse profile = raw("GET", "/api/v1/sellers/me", token, null);
        assertEquals("mp-cuenta-ana", text(profile.body(), "mpUserId"));
        assertEquals("LINKED", text(profile.body(), "mpConnectionStatus"));

        RawResponse commission = internalCommission(sellerId, "GPU", KEY);
        assertEquals("mp-cuenta-ana", text(commission.body(), "mpUserId"));
        assertEquals("LINKED", text(commission.body(), "connectionStatus"));

        assertEquals(409, raw("GET",
                "/api/v1/sellers/me/mercadopago/callback?state=" + state + "&code=otra",
                null, null).status());
    }

    @Test
    void rejectsInvalidOAuthStatesAndProviderFailures() {
        createSeller("ana@example.com", "20123456789");
        assertEquals(400, raw("GET",
                "/api/v1/sellers/me/mercadopago/callback?state=desconocido&code=abc",
                null, null).status());
        assertEquals(400, raw("GET",
                "/api/v1/sellers/me/mercadopago/callback?state=desconocido",
                null, null).status());

        String state = text(raw("POST", "/api/v1/sellers/me/mercadopago/authorize",
                token("ana@example.com"), null).body(), "authorizationUrl").split("state=")[1];
        auth.failure = new IllegalStateException("Mercado Pago no responde");
        assertEquals(502, raw("GET",
                "/api/v1/sellers/me/mercadopago/callback?state=" + state + "&code=abc",
                null, null).status());
        assertEquals("PENDING", connections.findAll().get(0).getStatus().name());
    }

    @Test
    void protectsInternalCommissionEndpointAndHidesItFromOpenApi() {
        String sellerId = createSeller("ana@example.com", "20123456789");
        assertEquals(401, internalCommission(sellerId, "GPU", null).status());
        assertEquals(401, internalCommission(sellerId, "GPU", "clave-invalida-1234567890123456")
                .status());
        assertEquals(404, internalCommission("vendedor-inexistente", "GPU", KEY).status());
        assertEquals(401, raw("POST", "/api/v1/sellers/me/mercadopago/authorize", null, null)
                .status());

        String spec = http.get().uri("/v3/api-docs").retrieve().body(String.class);
        assertNotNull(spec);
        assertTrue(spec.contains("/api/v1/sellers/me/commission"));
        assertTrue(spec.contains("/api/v1/sellers/me/mercadopago/authorize"));
        assertTrue(!spec.contains("/api/v1/sellers/internal/{id}/commission")
                || spec.contains("\"hidden\":true"));
    }

    private String createSeller(String email, String cuit) {
        RawResponse response = raw("POST", "/api/v1/sellers", token(email),
                "{\"legalName\":\"Vendedor SA\",\"cuit\":\"" + cuit + "\"}");
        assertEquals(201, response.status());
        return text(response.body(), "id");
    }

    private RawResponse internalCommission(String sellerId, String category, String key) {
        String path = "/api/v1/sellers/internal/" + sellerId + "/commission"
                + (category == null ? "" : "?category=" + category);
        return raw("GET", path, null, null,
                key == null ? null : Map.of("X-Internal-Api-Key", key));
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
            headers.forEach(spec::header);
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

    private String token(String email) {
        SecretKey key = Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8));
        return Jwts.builder().subject(email)
                .claim("role", "SELLER")
                .claim("roles", List.of("SELLER"))
                .signWith(key)
                .compact();
    }

    private BigDecimal decimal(String json, String field) {
        Matcher matcher = Pattern.compile("\"" + field + "\":([0-9.]+)").matcher(json);
        assertTrue(matcher.find(), "campo " + field + " ausente en " + json);
        return new BigDecimal(matcher.group(1));
    }

    private String text(String json, String field) {
        Matcher matcher = Pattern.compile("\"" + field + "\":\"([^\"]+)\"").matcher(json);
        assertTrue(matcher.find(), "campo " + field + " ausente en " + json);
        return matcher.group(1);
    }

    record RawResponse(int status, String body) {
    }
}
