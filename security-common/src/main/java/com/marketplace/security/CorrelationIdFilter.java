package com.marketplace.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletResponseWrapper;
import org.slf4j.MDC;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Toma o genera un correlation ID, lo expone en MDC y lo devuelve en la respuesta.
 *
 * <p>Se registra antes de la cadena de seguridad para que incluso un 401 quede
 * correlacionado. El valor se guarda también como atributo de la request para que
 * los re-despachos asíncronos y de error reutilicen el mismo ID.</p>
 */
public class CorrelationIdFilter extends OncePerRequestFilter {

    @Override
    protected boolean shouldNotFilterAsyncDispatch() {
        return false;
    }

    @Override
    protected boolean shouldNotFilterErrorDispatch() {
        return false;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        Object existing = request.getAttribute(CorrelationIds.REQUEST_ATTRIBUTE);
        String correlationId = existing instanceof String value
                ? value
                : CorrelationIds.resolve(request.getHeader(CorrelationIds.HEADER));
        request.setAttribute(CorrelationIds.REQUEST_ATTRIBUTE, correlationId);

        String previous = MDC.get(CorrelationIds.MDC_KEY);
        MDC.put(CorrelationIds.MDC_KEY, correlationId);
        response.setHeader(CorrelationIds.HEADER, correlationId);
        // Un proxy (gateway) puede añadir la cabecera del downstream: se fuerza un único valor canónico.
        HttpServletResponse wrapped = new HttpServletResponseWrapper(response) {
            @Override
            public void addHeader(String name, String value) {
                if (CorrelationIds.HEADER.equalsIgnoreCase(name)) {
                    setHeader(name, value);
                }
                else {
                    super.addHeader(name, value);
                }
            }
        };
        try {
            filterChain.doFilter(request, wrapped);
        } finally {
            if (previous == null) {
                MDC.remove(CorrelationIds.MDC_KEY);
            } else {
                MDC.put(CorrelationIds.MDC_KEY, previous);
            }
        }
    }
}
