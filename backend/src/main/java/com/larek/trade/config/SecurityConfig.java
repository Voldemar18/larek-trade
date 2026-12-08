package com.larek.trade.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Игра однопользовательская, поэтому классическая аутентификация не нужна.
 * CSRF отключён, сессии не создаются, а API защищено статическим ключом,
 * если он задан в конфигурации (game.security.api-key).
 */
@Configuration
@EnableConfigurationProperties(GameProperties.class)
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, GameProperties properties) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .cors(cors -> {
                })
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.GET, "/", "/index.html", "/assets/**", "/favicon.ico",
                                "/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**", "/actuator/health").permitAll()
                        .anyRequest().permitAll())
                .headers(headers -> headers.frameOptions(frame -> frame.sameOrigin()));

        if (properties.getSecurity().getApiKey() != null && !properties.getSecurity().getApiKey().isBlank()) {
            http.addFilterBefore(new ApiKeyFilter(properties.getSecurity().getApiKey()),
                    UsernamePasswordAuthenticationFilter.class);
        }
        return http.build();
    }

    static class ApiKeyFilter extends OncePerRequestFilter {

        private static final String HEADER = "X-Api-Key";
        private final String expected;

        ApiKeyFilter(String expected) {
            this.expected = expected;
        }

        @Override
        protected boolean shouldNotFilter(HttpServletRequest request) {
            String path = request.getRequestURI();
            return !path.startsWith("/api/");
        }

        @Override
        protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                throws ServletException, IOException {
            String provided = request.getHeader(HEADER);
            if (provided == null || !provided.equals(expected)) {
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                response.setContentType("application/json");
                response.getWriter().write("{\"code\":\"UNAUTHORIZED\",\"message\":\"Invalid API key\"}");
                return;
            }
            chain.doFilter(request, response);
        }
    }
}