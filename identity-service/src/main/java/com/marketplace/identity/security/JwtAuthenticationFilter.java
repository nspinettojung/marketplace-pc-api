package com.marketplace.identity.security;

import com.marketplace.identity.repository.BuyerRepository;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtService jwt;
    private final BuyerRepository buyers;

    public JwtAuthenticationFilter(JwtService jwt, BuyerRepository buyers) {
        this.jwt = jwt;
        this.buyers = buyers;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")
                && SecurityContextHolder.getContext().getAuthentication() == null) {
            try {
                String email = jwt.subjectOf(header.substring(7));
                buyers.findByEmail(email).ifPresent(buyer ->
                        SecurityContextHolder.getContext().setAuthentication(
                                new UsernamePasswordAuthenticationToken(buyer.getId(), null,
                                        List.of(new SimpleGrantedAuthority("ROLE_" + buyer.getRole())))));
            } catch (JwtException | IllegalArgumentException exception) {
                // Token presente pero inválido/vencido: 401 uniforme aunque la ruta sea pública.
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                response.setContentType("application/json;charset=UTF-8");
                response.getWriter().write("{\"status\":401,\"error\":\"Unauthorized\","
                        + "\"message\":\"se requiere autenticación\"}");
                return;
            }
        }
        chain.doFilter(request, response);
    }
}
