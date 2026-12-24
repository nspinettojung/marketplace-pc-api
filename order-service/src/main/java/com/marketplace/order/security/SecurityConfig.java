package com.marketplace.order.security;

import jakarta.servlet.DispatcherType;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, JwtService jwt) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        // El re-despacho a /error no pasa por el filtro JWT; sin esto los
                        // errores de negocio se convertirían en 401.
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers("/v3/api-docs", "/v3/api-docs/**", "/swagger-ui.html", "/swagger-ui/**").permitAll()
                        .requestMatchers("/actuator", "/actuator/**").permitAll()
                        // Callback interno que usa payment-service; se protege con X-Internal-Api-Key.
                        .requestMatchers(HttpMethod.POST, "/api/v1/orders/*/payment").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/orders/*/cancel").permitAll()
                        // Endpoints internos que usan shipping-service y review-service; se
                        // protegen con clave interna.
                        .requestMatchers(HttpMethod.GET, "/api/v1/orders/internal/**").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/orders/internal/returns/refunds/retry").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/orders/sub-orders/*").permitAll()
                        .requestMatchers(HttpMethod.PATCH, "/api/v1/orders/sub-orders/*/status").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/orders/returns/*/approve").hasAnyRole("ADMIN", "SUPPORT")
                        .requestMatchers(HttpMethod.POST, "/api/v1/orders/returns/*/reject").hasAnyRole("ADMIN", "SUPPORT")
                        .anyRequest().hasAnyRole("BUYER", "SELLER", "ADMIN", "SUPPORT"))
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint((request, response, exception) -> {
                            response.setStatus(HttpStatus.UNAUTHORIZED.value());
                            response.setContentType("application/json;charset=UTF-8");
                            response.getWriter().write("{\"status\":401,\"error\":\"Unauthorized\","
                                    + "\"message\":\"se requiere autenticación\"}");
                        })
                        .accessDeniedHandler((request, response, exception) -> {
                            response.setStatus(HttpStatus.FORBIDDEN.value());
                            response.setContentType("application/json;charset=UTF-8");
                            response.getWriter().write("{\"status\":403,\"error\":\"Forbidden\","
                                    + "\"message\":\"permisos insuficientes\"}");
                        }))
                .addFilterBefore(new JwtAuthenticationFilter(jwt),
                        UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }
}
