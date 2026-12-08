package com.marketplace.identity.api;

import com.marketplace.identity.repository.BuyerRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Prueba los status por HTTP real: MockMvc no ejecuta el re-despacho a /error,
 * que es donde los errores de negocio se convertían en 401.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.datasource.url=jdbc:h2:mem:identity-http;MODE=PostgreSQL;DB_CLOSE_DELAY=-1")
class IdentityHttpStatusIntegrationTest {

    @LocalServerPort int port;

    @Autowired BuyerRepository buyers;

    RestClient http;

    @BeforeEach
    void setUp() {
        buyers.deleteAll();
        http = RestClient.builder().baseUrl("http://localhost:" + port).build();
    }

    @Test
    void returnsRealHttpStatusForBusinessErrors() {
        assertEquals(201, register("ana@example.com", "secreto123"));
        assertEquals(409, register("ana@example.com", "otraClave123"));
        assertEquals(400, register("no-es-un-email", "secreto123"));
        assertEquals(400, register("nuevo@example.com", ""));
        assertEquals(401, login("ana@example.com", "incorrecta"));
    }

    @Test
    void includesBusinessErrorMessageInBody() {
        assertEquals(201, register("ana@example.com", "secreto123"));

        String body = http.post()
                .uri("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("email", "ana@example.com", "password", "otraClave123"))
                .exchange((request, response) ->
                        new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8));

        assertTrue(body.contains("el email ya está registrado"));
    }

    @Test
    void returnsOwnDataOverHttp() {        assertEquals(201, register("bob@example.com", "secreto123"));

        AuthController.LoginResponse session = http.post()
                .uri("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("email", "bob@example.com", "password", "secreto123"))
                .retrieve().body(AuthController.LoginResponse.class);
        assertNotNull(session);
        assertNotNull(session.token());

        MeController.MeResponse me = http.get()
                .uri("/api/v1/me")
                .header("Authorization", "Bearer " + session.token())
                .retrieve().body(MeController.MeResponse.class);
        assertNotNull(me);
        assertEquals("bob@example.com", me.email());
        assertEquals("BUYER", me.role());
        assertNotNull(me.id());

        assertEquals(401, meStatus(null));
    }

    @Test
    void rejectsInvalidBearerOnPublicAuthRoutes() {
        String body = http.post()
                .uri("/api/v1/auth/login")
                .header("Authorization", "Bearer no-es-un-jwt")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("email", "ana@example.com", "password", "secreto123"))
                .exchange((request, response) -> {
                    assertEquals(401, response.getStatusCode().value());
                    return new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8);
                });

        assertTrue(body.contains("\"status\":401"));
        assertTrue(body.contains("se requiere autenticación"));
    }

    private int register(String email, String password) {
        return http.post()
                .uri("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("email", email, "password", password))
                .exchange((request, response) -> response.getStatusCode().value());
    }

    private int login(String email, String password) {
        return http.post()
                .uri("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("email", email, "password", password))
                .exchange((request, response) -> response.getStatusCode().value());
    }

    private int meStatus(String token) {
        RestClient.RequestHeadersSpec<?> request = http.get().uri("/api/v1/me");
        if (token != null) {
            request = request.header("Authorization", "Bearer " + token);
        }
        return request.exchange((req, response) -> response.getStatusCode().value());
    }
}
