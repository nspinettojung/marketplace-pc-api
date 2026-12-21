package com.marketplace.compatibility.api;

import com.marketplace.security.CorrelationIds;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ObservabilityIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Value("${internal.api-key}") String internalApiKey;

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    void generatesCorrelationIdAndRestoresMdc() throws Exception {
        MDC.put(CorrelationIds.MDC_KEY, "previo");

        MvcResult result = mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(header().exists(CorrelationIds.HEADER))
                .andReturn();

        String correlationId = result.getResponse().getHeader(CorrelationIds.HEADER);
        assertNotNull(correlationId);
        assertEquals(correlationId, UUID.fromString(correlationId).toString());
        assertEquals("previo", MDC.get(CorrelationIds.MDC_KEY));
    }

    @Test
    void leavesNoMdcValueWhenThereWasNoPreviousOne() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(header().exists(CorrelationIds.HEADER));

        assertNull(MDC.get(CorrelationIds.MDC_KEY));
    }

    @Test
    void exposesPrometheusMetricsOnlyWithInternalKey() throws Exception {
        mockMvc.perform(get("/actuator/prometheus"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().exists(CorrelationIds.HEADER));

        mockMvc.perform(get("/actuator/prometheus")
                        .header("X-Internal-Api-Key", internalApiKey))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("jvm_memory_used_bytes")));
    }
}
