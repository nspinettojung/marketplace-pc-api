package com.marketplace.shipping.security;

import jakarta.servlet.DispatcherType;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, JwtService jwt) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        // El re-despacho a /error no pasa por el filtro JWT.
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        // Cotización y seguimiento público.
                        .requestMatchers(HttpMethod.POST, "/api/v1/shipping/quotes").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/shipping/tracking/*").permitAll()
                        // Webhook del operador; se protege con X-Internal-Api-Key.
                        .requestMatchers(HttpMethod.POST, "/api/v1/shipping/webhooks/tracking").permitAll()
                        .anyRequest().authenticated())
                .exceptionHandling(ex -> ex.authenticationEntryPoint(
                        new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                .addFilterBefore(new JwtAuthenticationFilter(jwt),
                        UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }
}
