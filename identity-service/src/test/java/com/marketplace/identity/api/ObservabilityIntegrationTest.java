package com.marketplace.identity.api;

import com.marketplace.security.CorrelationIds;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ObservabilityIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Value("${internal.api-key}") String internalApiKey;

    @Test
    void correlatesRejectedActuatorRequestsBeforeSecurity() throws Exception {
        mockMvc.perform(get("/actuator/prometheus")
                        .header(CorrelationIds.HEADER, "obs-jwt-123"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(CorrelationIds.HEADER, "obs-jwt-123"));
    }

    @Test
    void exposesPrometheusWithInternalKeyWithoutJwt() throws Exception {
        mockMvc.perform(get("/actuator/prometheus")
                        .header("X-Internal-Api-Key", internalApiKey))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("jvm_memory_used_bytes")));
    }
}
