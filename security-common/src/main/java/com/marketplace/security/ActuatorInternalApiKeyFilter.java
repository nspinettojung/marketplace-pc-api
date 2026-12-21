package com.marketplace.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Protege los endpoints de actuator con la clave interna compartida.
 *
 * <p>{@code /actuator/health} queda público para los health checks; el resto
 * (métricas, Prometheus, info, loggers) solo responde con {@code X-Internal-Api-Key}.
 * Se registra antes de Spring Security para que la decisión no dependa de un JWT.</p>
 */
public class ActuatorInternalApiKeyFilter extends OncePerRequestFilter {

    static final String API_KEY_HEADER = "X-Internal-Api-Key";

    private final String internalApiKey;

    public ActuatorInternalApiKeyFilter(String internalApiKey) {
        this.internalApiKey = internalApiKey;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        String contextPath = request.getContextPath();
        if (contextPath != null && !contextPath.isEmpty() && path.startsWith(contextPath)) {
            path = path.substring(contextPath.length());
        }
        boolean actuatorPath = path.equals("/actuator") || path.startsWith("/actuator/");
        boolean healthPath = path.equals("/actuator/health") || path.startsWith("/actuator/health/");
        return !actuatorPath || healthPath;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        if (!keyMatches(request.getHeader(API_KEY_HEADER))) {
            response.setStatus(HttpStatus.UNAUTHORIZED.value());
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write("{\"status\":401,\"error\":\"Unauthorized\","
                    + "\"message\":\"clave interna inválida\"}");
            return;
        }
        filterChain.doFilter(request, response);
    }

    private boolean keyMatches(String apiKey) {
        if (apiKey == null || internalApiKey == null || internalApiKey.isBlank()) {
            return false;
        }
        return MessageDigest.isEqual(apiKey.getBytes(StandardCharsets.UTF_8),
                internalApiKey.getBytes(StandardCharsets.UTF_8));
    }
}
