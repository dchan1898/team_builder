package com.capstone.backend.config;

import com.capstone.backend.common.SessionUsers;
import jakarta.servlet.http.HttpSession;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpMethod;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.web.cors.CorsConfiguration;

/**
 * Production-only global API access policy for the existing session login.
 * Login currently writes LOGIN_USER_ID rather than a Spring Authentication.
 * Keep the existing session identity model and enforce it globally here.
 *
 * This is NOT enabled in development/test profiles. The production frontend
 * must request /api/auth/csrf and send X-XSRF-TOKEN on state-changing calls.
 */
@Configuration
@Profile("prod")
public class ProductionSecurityConfig {
    @Bean
    SecurityFilterChain productionSecurityFilterChain(
        HttpSecurity http, SessionUsers sessionUsers, @Value("${security.allowed-origin:}") String allowedOrigin) throws Exception {

        http
            .csrf(csrf -> csrf
                .csrfTokenRepository(CookieCsrfTokenRepository.withHttpOnlyFalse())
                .csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler()))
            .cors(cors -> cors.configurationSource(request -> {
                CorsConfiguration cfg = new CorsConfiguration();
                cfg.setAllowedOrigins(allowedOrigin.isBlank()
                    ? List.of() : List.of(allowedOrigin));
                cfg.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
                cfg.setAllowedHeaders(List.of("Content-Type", "X-XSRF-TOKEN", "X-CSRF-TOKEN"));
                cfg.setAllowCredentials(true);
                return cfg;
            }))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                .requestMatchers("/api/auth/signup", "/api/auth/login", "/api/auth/csrf", "/api/auth/email/verify", "/api/auth/email/resend", "/api/auth/logout").permitAll()
                .requestMatchers("/api/**").access((authentication, context) -> {
                    HttpSession session = context.getRequest().getSession(false);
                    boolean loggedIn;
                    try { sessionUsers.require(session); loggedIn = true; }
                    catch (org.springframework.web.server.ResponseStatusException ex) { loggedIn = false; }
                    return new AuthorizationDecision(loggedIn);
                })
                .anyRequest().permitAll())
            .exceptionHandling(handler -> handler
                .authenticationEntryPoint((request, response, exception) ->
                    response.sendError(401, "Login required")));
        return http.build();
    }
}
