package com.opspilot.common.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Milestone 0 security baseline.
 *
 * Authentication (JWT) is NOT implemented yet. Until it is, the rule is
 * "deny by default": only the explicitly listed public endpoints are reachable,
 * everything else returns 401/403. This way no future endpoint is accidentally public.
 */
@Configuration
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                // REST API with token auth (later) -> no browser session cookies -> CSRF not applicable
                .csrf(AbstractHttpConfigurer::disable)
                // Never create an HTTP session; every request must carry its own credentials
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                // No HTML login page or basic-auth popup for an API
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
                        .requestMatchers("/api/v1/system/ping").permitAll()
                        .anyRequest().denyAll()
                );
        return http.build();
    }
}
