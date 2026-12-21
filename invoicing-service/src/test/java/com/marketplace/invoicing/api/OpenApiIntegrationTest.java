package com.marketplace.invoicing.api;

import com.marketplace.security.CorrelationIds;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class OpenApiIntegrationTest {

    @Autowired MockMvc mockMvc;

    @Test
    void exposesOpenApiSpecWithPublicEndpoints() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.openapi").exists())
                .andExpect(jsonPath("$.paths['/api/v1/invoices/me']").exists());
    }

    @Test
    void hidesInternalEndpointsFromPublicSpec() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/v1/invoices/internal/issue']").doesNotExist());
    }

    @Test
    void exposesPublicHealthWithCorrelationId() throws Exception {
        mockMvc.perform(get("/actuator/health")
                        .header(CorrelationIds.HEADER, "obs-test-123"))
                .andExpect(status().isOk())
                .andExpect(header().string(CorrelationIds.HEADER, "obs-test-123"))
                .andExpect(jsonPath("$.status").value("UP"));
    }
}
