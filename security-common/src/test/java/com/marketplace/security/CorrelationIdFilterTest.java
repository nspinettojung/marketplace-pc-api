package com.marketplace.security;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import jakarta.servlet.FilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CorrelationIdFilterTest {

    private final CorrelationIdFilter filter = new CorrelationIdFilter();

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    void propagatesValidHeaderAndRestoresPreviousMdcValue() throws Exception {
        MDC.put(CorrelationIds.MDC_KEY, "previo");
        MockHttpServletRequest request = request("cli-123-abc");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> inside = new AtomicReference<>();

        filter.doFilter(request, response,
                (req, res) -> inside.set(MDC.get(CorrelationIds.MDC_KEY)));

        assertEquals("cli-123-abc", inside.get());
        assertEquals("cli-123-abc", response.getHeader(CorrelationIds.HEADER));
        assertEquals("cli-123-abc", request.getAttribute(CorrelationIds.REQUEST_ATTRIBUTE));
        assertEquals("previo", MDC.get(CorrelationIds.MDC_KEY));
    }

    @Test
    void generatesUuidWhenHeaderIsMissing() throws Exception {
        MockHttpServletRequest request = request(null);
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> inside = new AtomicReference<>();

        filter.doFilter(request, response,
                (req, res) -> inside.set(MDC.get(CorrelationIds.MDC_KEY)));

        assertNotNullUuid(inside.get());
        assertEquals(inside.get(), response.getHeader(CorrelationIds.HEADER));
        assertNull(MDC.get(CorrelationIds.MDC_KEY));
    }

    @Test
    void replacesUnsafeHeaderWithUuid() throws Exception {
        String unsafe = "mal\nX-Header: inyectado";
        MockHttpServletRequest request = request(unsafe);
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> inside = new AtomicReference<>();

        filter.doFilter(request, response,
                (req, res) -> inside.set(MDC.get(CorrelationIds.MDC_KEY)));

        assertNotNullUuid(inside.get());
        assertNotEquals(unsafe, response.getHeader(CorrelationIds.HEADER));
        assertNull(MDC.get(CorrelationIds.MDC_KEY));
    }

    @Test
    void reusesIdStoredOnRequestForAnotherDispatch() throws Exception {
        MockHttpServletRequest request = request("primero");
        request.setAttribute(CorrelationIds.REQUEST_ATTRIBUTE, "reutilizado");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> inside = new AtomicReference<>();

        filter.doFilter(request, response,
                (req, res) -> inside.set(MDC.get(CorrelationIds.MDC_KEY)));

        assertEquals("reutilizado", inside.get());
        assertEquals("reutilizado", response.getHeader(CorrelationIds.HEADER));
    }

    @Test
    void keepsSingleCorrelationHeaderWhenDownstreamAddsIt() throws Exception {
        MockHttpServletRequest request = request("cli-123-abc");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> {
            var httpResponse = (jakarta.servlet.http.HttpServletResponse) res;
            httpResponse.addHeader(CorrelationIds.HEADER, "cli-123-abc");
            httpResponse.addHeader("Otra-Cabecera", "valor");
        });

        assertEquals(1, response.getHeaders(CorrelationIds.HEADER).size());
        assertEquals("cli-123-abc", response.getHeader(CorrelationIds.HEADER));
        assertEquals("valor", response.getHeader("Otra-Cabecera"));
    }

    private static MockHttpServletRequest request(String correlationId) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/prueba");
        if (correlationId != null) {
            request.addHeader(CorrelationIds.HEADER, correlationId);
        }
        return request;
    }

    private static void assertNotNullUuid(String value) {
        assertTrue(value != null && !value.isBlank(), "debe generar un ID");
        assertEquals(value, UUID.fromString(value).toString());
    }
}
