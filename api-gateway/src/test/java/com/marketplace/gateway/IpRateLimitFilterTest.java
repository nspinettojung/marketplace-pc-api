package com.marketplace.gateway;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IpRateLimitFilterTest {

    @Test
    void allowsUpToBurstAndThenReturns429WithRetryAfter() throws Exception {
        IpRateLimitFilter filter = new IpRateLimitFilter(1, 1);
        AtomicBoolean firstCalled = new AtomicBoolean();
        AtomicBoolean secondCalled = new AtomicBoolean();

        filter.doFilter(request("GET", "/api/v1/catalog/products"), new MockHttpServletResponse(),
                (request, response) -> firstCalled.set(true));
        MockHttpServletResponse rejected = new MockHttpServletResponse();
        filter.doFilter(request("GET", "/api/v1/catalog/products"), rejected,
                (request, response) -> secondCalled.set(true));

        assertTrue(firstCalled.get());
        assertFalse(secondCalled.get());
        assertEquals(429, rejected.getStatus());
        assertNotNull(rejected.getHeader(IpRateLimitFilter.RETRY_AFTER_HEADER));
        assertEquals("0", rejected.getHeader(IpRateLimitFilter.REMAINING_HEADER));
        assertTrue(rejected.getContentAsString().contains("límite de solicitudes excedido"));
    }

    @Test
    void tracksEachIpIndependently() throws Exception {
        IpRateLimitFilter filter = new IpRateLimitFilter(1, 1);
        AtomicBoolean otherCalled = new AtomicBoolean();

        filter.doFilter(request("GET", "/api/v1/catalog/products"), new MockHttpServletResponse(),
                (request, response) -> {
                });
        filter.doFilter(request("GET", "/api/v1/catalog/products", "203.0.113.9"), new MockHttpServletResponse(),
                (request, response) -> otherCalled.set(true));

        assertTrue(otherCalled.get());
    }

    @Test
    void preflightAndHealthDoNotConsumeTokens() throws Exception {
        IpRateLimitFilter filter = new IpRateLimitFilter(1, 1);
        AtomicInteger chainCalls = new AtomicInteger();

        filter.doFilter(request("GET", "/api/v1/catalog/products"), new MockHttpServletResponse(),
                (request, response) -> chainCalls.incrementAndGet());
        filter.doFilter(request("OPTIONS", "/api/v1/catalog/products"), new MockHttpServletResponse(),
                (request, response) -> chainCalls.incrementAndGet());
        filter.doFilter(request("GET", "/actuator/health"), new MockHttpServletResponse(),
                (request, response) -> chainCalls.incrementAndGet());
        MockHttpServletResponse rejected = new MockHttpServletResponse();
        filter.doFilter(request("GET", "/api/v1/catalog/products"), rejected,
                (request, response) -> chainCalls.incrementAndGet());

        assertEquals(3, chainCalls.get());
        assertEquals(429, rejected.getStatus());
    }

    private static MockHttpServletRequest request(String method, String path) {
        return request(method, path, "203.0.113.10");
    }

    private static MockHttpServletRequest request(String method, String path, String ip) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        request.setRemoteAddr(ip);
        return request;
    }
}
