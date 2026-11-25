package com.opspilot.common.config;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * Security baseline.
 *
 * Authentication (JWT) is NOT implemented yet. Until it is, the rule is
 * "deny by default": only the explicitly listed public endpoints are reachable,
 * everything else returns 401/403. This way no future endpoint is accidentally public.
 */
@Configuration
public class SecurityConfig {

    /**
     * Spring MVC's exception resolver. Security errors happen in the FILTER chain, before any
     * controller runs, so @RestControllerAdvice would never see them. Handing them to this resolver
     * routes them into GlobalExceptionHandler, so 401/403 use the same JSON format as every other error.
     */
    private final HandlerExceptionResolver exceptionResolver;

    public SecurityConfig(@Qualifier("handlerExceptionResolver") HandlerExceptionResolver exceptionResolver) {
        this.exceptionResolver = exceptionResolver;
    }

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
                .exceptionHandling(eh -> eh
                        // not logged in -> 401
                        .authenticationEntryPoint((request, response, ex) ->
                                exceptionResolver.resolveException(request, response, null, ex))
                        // logged in but not allowed -> 403
                        .accessDeniedHandler((request, response, ex) ->
                                exceptionResolver.resolveException(request, response, null, ex))
                )
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
                        .requestMatchers("/api/v1/system/ping").permitAll()
                        // Spring forwards errors to /error internally; let that through so error bodies render
                        .requestMatchers("/error").permitAll()
                        .anyRequest().denyAll()
                );
        return http.build();
    }
}
