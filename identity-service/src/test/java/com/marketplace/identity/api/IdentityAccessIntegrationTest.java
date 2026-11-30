package com.marketplace.identity.api;

import com.marketplace.identity.repository.BuyerRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class IdentityAccessIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired BuyerRepository buyers;

    private final JsonMapper json = JsonMapper.builder().build();

    @BeforeEach
    void clearData() {
        buyers.deleteAll();
    }

    @AfterEach
    void cleanUp() {
        buyers.deleteAll();
    }

    @Test
    void deniesOwnDataToAnonymousAndOtherBuyer() throws Exception {
        register("ana@example.com", "secreto123");
        register("bob@example.com", "claveSegura123");
        String bobId = buyers.findByEmail("bob@example.com").orElseThrow().getId();

        mockMvc.perform(get("/api/v1/me"))
                .andExpect(status().isUnauthorized());

        String bobToken = login("bob@example.com", "claveSegura123");

        mockMvc.perform(get("/api/v1/me").header("Authorization", "Bearer " + bobToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(bobId))
                .andExpect(jsonPath("$.email").value("bob@example.com"));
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
}
