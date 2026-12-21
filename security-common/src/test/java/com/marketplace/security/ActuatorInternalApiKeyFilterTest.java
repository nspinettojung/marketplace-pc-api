package com.marketplace.security;

import org.junit.jupiter.api.Test;
import jakarta.servlet.FilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ActuatorInternalApiKeyFilterTest {

    private static final String KEY = "clave-interna-para-desarrollo-1234567890";

    private final ActuatorInternalApiKeyFilter filter = new ActuatorInternalApiKeyFilter(KEY);

    @Test
    void healthIsPublic() throws Exception {
        MockHttpServletRequest request = request("/actuator/health");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean called = new AtomicBoolean();

        filter.doFilter(request, response,
                (req, res) -> called.set(true));

        assertTrue(called.get());
        assertEquals(200, response.getStatus());
    }

    @Test
    void rejectsMetricsWithoutInternalKey() throws Exception {
        assertRejected(request("/actuator/prometheus"), null);
    }

    @Test
    void rejectsMetricsWithWrongInternalKey() throws Exception {
        assertRejected(request("/actuator/prometheus"), "clave-erronea");
    }

    @Test
    void acceptsMetricsWithValidInternalKey() throws Exception {
        MockHttpServletRequest request = request("/actuator/prometheus");
        request.addHeader(ActuatorInternalApiKeyFilter.API_KEY_HEADER, KEY);
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean called = new AtomicBoolean();

        filter.doFilter(request, response,
                (req, res) -> called.set(true));

        assertTrue(called.get());
        assertEquals(200, response.getStatus());
    }

    @Test
    void doesNotFilterBusinessEndpoints() throws Exception {
        MockHttpServletRequest request = request("/api/v1/payments");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean called = new AtomicBoolean();

        filter.doFilter(request, response,
                (req, res) -> called.set(true));

        assertTrue(called.get());
    }

    private void assertRejected(MockHttpServletRequest request, String apiKey) throws Exception {
        if (apiKey != null) {
            request.addHeader(ActuatorInternalApiKeyFilter.API_KEY_HEADER, apiKey);
        }
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicBoolean called = new AtomicBoolean();

        filter.doFilter(request, response,
                (req, res) -> called.set(true));

        assertFalse(called.get());
        assertEquals(401, response.getStatus());
        assertTrue(response.getContentAsString().contains("clave interna inválida"));
    }

    private static MockHttpServletRequest request(String path) {
        return new MockHttpServletRequest("GET", path);
    }
}
