package com.marketplace.identity.api;

import com.marketplace.identity.repository.BuyerRepository;
import com.marketplace.identity.security.JwtService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

import javax.crypto.SecretKey;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class RbacIdentityIntegrationTest {

    private static final String KEY = "clave-interna-para-desarrollo-1234567890";

    @Autowired MockMvc mockMvc;
    @Autowired BuyerRepository buyers;
    @Autowired JdbcTemplate jdbc;
    @Autowired JwtService jwt;
    @Value("${jwt.secret}") String jwtSecret;

    private final JsonMapper json = JsonMapper.builder().build();

    @BeforeEach
    @AfterEach
    void clearData() {
        buyers.deleteAll();
    }

    @Test
    void loginIncludesRolesAndLegacyRoleClaim() throws Exception {
        register("ana@example.com", "secreto123");
        String token = login("ana@example.com", "secreto123");

        var claims = jwt.claimsOf(token);
        assertEquals("BUYER", claims.get("role"));
        assertEquals(List.of("BUYER"), claims.get("roles", List.class));

        mockMvc.perform(get("/api/v1/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("BUYER"))
                .andExpect(jsonPath("$.roles[0]").value("BUYER"));
    }

    @Test
    void internalRoleEndpointRequiresKeyAndValidatesInput() throws Exception {
        register("ana@example.com", "secreto123");

        mockMvc.perform(post("/internal/users/ana@example.com/role")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"ADMIN\"}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/internal/users/ana@example.com/role")
                        .header("X-Internal-Api-Key", "otra-clave")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"ADMIN\"}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/internal/users/ana@example.com/role")
                        .header("X-Internal-Api-Key", KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"ROOT\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/internal/users/noexiste@example.com/role")
                        .header("X-Internal-Api-Key", KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"ADMIN\"}"))
                .andExpect(status().isNotFound());

        assertEquals("BUYER", buyers.findByEmail("ana@example.com").orElseThrow().getRole());
    }

    @Test
    void assignsAdditionalRoleAndNextLoginContainsBothRoles() throws Exception {
        register("ana@example.com", "secreto123");

        mockMvc.perform(post("/internal/users/ana@example.com/role")
                        .header("X-Internal-Api-Key", KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"SELLER\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("SELLER"))
                .andExpect(jsonPath("$.roles[0]").value("BUYER"))
                .andExpect(jsonPath("$.roles[1]").value("SELLER"));

        String token = login("ana@example.com", "secreto123");
        assertEquals("SELLER", jwt.claimsOf(token).get("role"));
        assertEquals(List.of("BUYER", "SELLER"), jwt.claimsOf(token).get("roles", List.class));

        mockMvc.perform(get("/api/v1/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("SELLER"))
                .andExpect(jsonPath("$.roles[1]").value("SELLER"));
    }

    @Test
    void matrixOfRolesForMeEndpoint() throws Exception {
        register("ana@example.com", "secreto123");
        String buyerToken = login("ana@example.com", "secreto123");

        mockMvc.perform(get("/api/v1/me"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/v1/me").header("Authorization", "Bearer " + buyerToken))
                .andExpect(status().isOk());

        for (String role : List.of("ADMIN", "SUPPORT", "SELLER")) {
            mockMvc.perform(post("/internal/users/ana@example.com/role")
                            .header("X-Internal-Api-Key", KEY)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"role\":\"" + role + "\"}"))
                    .andExpect(status().isOk());
            String token = legacyToken("ana@example.com", role);
            mockMvc.perform(get("/api/v1/me").header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.role").value(role));
        }

        jdbc.update("UPDATE buyers SET role = 'ROOT', roles = 'ROOT' WHERE email = ?",
                "ana@example.com");
        String unknownRoleToken = legacyToken("ana@example.com", "ROOT");
        mockMvc.perform(get("/api/v1/me").header("Authorization", "Bearer " + unknownRoleToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void oldTokensWithoutRolesClaimKeepWorking() throws Exception {
        register("ana@example.com", "secreto123");
        String legacyToken = legacyToken("ana@example.com", "BUYER");

        mockMvc.perform(get("/api/v1/me").header("Authorization", "Bearer " + legacyToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("ana@example.com"));
    }

    private void register(String email, String password) throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isCreated());
    }

    private String login(String email, String password) throws Exception {
        String body = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(body).get("token").asText();
    }

    private String legacyToken(String email, String role) {
        SecretKey key = Keys.hmacShaKeyFor(jwtSecret.getBytes(StandardCharsets.UTF_8));
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(email)
                .claim("role", role)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(3600)))
                .signWith(key)
                .compact();
    }
}
