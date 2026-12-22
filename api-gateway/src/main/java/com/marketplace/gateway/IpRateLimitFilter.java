package com.marketplace.gateway;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Limita las peticiones por IP con un token bucket simple, en memoria.
 *
 * <p>No usa X-Forwarded-For: detrás de un proxy habría que configurar proxies de
 * confianza antes de tomar esa cabecera. El estado es local a esta instancia, así que
 * con varias réplicas hará falta un almacén compartido.</p>
 */
public class IpRateLimitFilter extends OncePerRequestFilter {

    static final String REMAINING_HEADER = "X-RateLimit-Remaining";
    static final String LIMIT_HEADER = "X-RateLimit-Limit";
    static final String RETRY_AFTER_HEADER = "Retry-After";

    private static final int MAX_TRACKED_IPS = 10_000;
    private static final double NANOS_PER_SECOND = 1_000_000_000d;

    private final double permitsPerSecond;
    private final int burst;
    private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();

    public IpRateLimitFilter(double permitsPerSecond, int burst) {
        if (permitsPerSecond <= 0 || burst < 1) {
            throw new IllegalArgumentException("rps debe ser > 0 y burst >= 1");
        }
        this.permitsPerSecond = permitsPerSecond;
        this.burst = burst;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        // El preflight no consume tokens y la salud no debe caer por tráfico de clientes.
        return "OPTIONS".equalsIgnoreCase(request.getMethod())
                || request.getRequestURI().startsWith("/actuator/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        long now = System.nanoTime();
        if (buckets.size() > MAX_TRACKED_IPS) {
            buckets.clear();
        }
        Bucket bucket = buckets.computeIfAbsent(clientIp(request), ip -> new Bucket(burst, now));

        boolean allowed;
        long remaining;
        int retryAfter = Math.max(1, (int) Math.ceil(1d / permitsPerSecond));
        synchronized (bucket) {
            refill(bucket, now);
            allowed = bucket.tokens >= 1d;
            if (allowed) {
                bucket.tokens -= 1d;
            } else {
                retryAfter = Math.max(retryAfter,
                        (int) Math.ceil((1d - bucket.tokens) / permitsPerSecond));
            }
            remaining = (long) bucket.tokens;
        }

        response.setHeader(LIMIT_HEADER, String.valueOf(burst));
        response.setHeader(REMAINING_HEADER, String.valueOf(remaining));
        if (!allowed) {
            response.setStatus(429);
            response.setHeader(RETRY_AFTER_HEADER, String.valueOf(retryAfter));
            response.setContentType("application/json");
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.getOutputStream().write(("{\"status\":429,\"error\":\"Too Many Requests\","
                    + "\"message\":\"límite de solicitudes excedido\"}").getBytes(StandardCharsets.UTF_8));
            return;
        }
        filterChain.doFilter(request, response);
    }

    private void refill(Bucket bucket, long now) {
        long elapsed = Math.max(0L, now - bucket.lastRefillNanos);
        bucket.tokens = Math.min(burst, bucket.tokens + (elapsed / NANOS_PER_SECOND) * permitsPerSecond);
        bucket.lastRefillNanos = now;
    }

    private static String clientIp(HttpServletRequest request) {
        String remote = request.getRemoteAddr();
        return remote == null || remote.isBlank() ? "unknown" : remote;
    }

    private static final class Bucket {
        private double tokens;
        private long lastRefillNanos;

        private Bucket(int capacity, long lastRefillNanos) {
            this.tokens = capacity;
            this.lastRefillNanos = lastRefillNanos;
        }
    }
}
