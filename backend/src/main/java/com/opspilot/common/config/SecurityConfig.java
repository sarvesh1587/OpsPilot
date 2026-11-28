package com.opspilot.common.config;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.access.hierarchicalroles.RoleHierarchy;
import org.springframework.security.access.hierarchicalroles.RoleHierarchyImpl;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * Stateless JWT security (Milestone 2).
 *
 * URL rules are coarse ("who may enter this area"); fine-grained rules ("only the assigned technician")
 * go on service/controller methods with @PreAuthorize or in service code.
 */
@Configuration
@EnableMethodSecurity // enables @PreAuthorize on methods
public class SecurityConfig {

    /**
     * Spring MVC's exception resolver. Security errors happen in the FILTER chain, before any
     * controller runs, so @RestControllerAdvice would never see them. Handing them to this resolver
     * routes them into GlobalExceptionHandler, so 401/403 use the same JSON format as every other error.
     */
    private final HandlerExceptionResolver exceptionResolver;

    /** Without a separate management port (local dev) metrics are not reachable at all. */
    private final ManagementPort managementPort;

    public SecurityConfig(@Qualifier("handlerExceptionResolver") HandlerExceptionResolver exceptionResolver,
                          ManagementPort managementPort) {
        this.exceptionResolver = exceptionResolver;
        this.managementPort = managementPort;
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http,
                                            JwtAuthenticationConverter jwtAuthenticationConverter) throws Exception {
        AuthenticationEntryPoint toProblemDetail401 = (request, response, ex) ->
                exceptionResolver.resolveException(request, response, null, ex);
        AccessDeniedHandler toProblemDetail403 = (request, response, ex) ->
                exceptionResolver.resolveException(request, response, null, ex);

        http
                // Bearer tokens in a header are not sent automatically by browsers -> CSRF not applicable.
                // The refresh cookie is protected by SameSite=Strict + Path (see RefreshTokenCookies).
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                // Read "Authorization: Bearer <jwt>", verify it with our JwtDecoder, build the Authentication
                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter))
                        .authenticationEntryPoint(toProblemDetail401)
                        .accessDeniedHandler(toProblemDetail403))
                .exceptionHandling(eh -> eh
                        .authenticationEntryPoint(toProblemDetail401)
                        .accessDeniedHandler(toProblemDetail403))
                .authorizeHttpRequests(auth -> auth
                        // public
                        .requestMatchers("/actuator/health", "/actuator/health/**", "/livez", "/readyz").permitAll()
                        // metrics: only when the request arrived on the separate management port, which is not
                        // published to the internet (D-046). On the public port this falls through to denyAll.
                        .requestMatchers(request -> managementPort.matches(request.getLocalPort())
                                && "/actuator/prometheus".equals(request.getRequestURI())).permitAll()
                        .requestMatchers("/api/v1/system/ping").permitAll()
                        .requestMatchers("/api/v1/auth/login", "/api/v1/auth/refresh", "/api/v1/auth/logout",
                                "/api/v1/platform/auth/login").permitAll()
                        .requestMatchers("/api/v1/invitations/accept").permitAll()
                        .requestMatchers("/api/v1/auth/password-reset", "/api/v1/auth/password-reset/confirm").permitAll()
                        .requestMatchers("/api/v1/signup", "/api/v1/signup/**").permitAll()
                        // Razorpay calls this; it proves itself with an HMAC signature, not a login (D-082)
                        .requestMatchers(org.springframework.http.HttpMethod.POST, "/api/v1/webhooks/razorpay").permitAll()
                        .requestMatchers("/error").permitAll()
                        // platform area: SUPER_ADMIN only
                        .requestMatchers("/api/v1/platform/**").hasRole("SUPER_ADMIN")
                        // every other API needs a valid token; modules add role checks on top
                        .requestMatchers("/api/v1/**").authenticated()
                        // anything outside /api/v1 that isn't listed above
                        .anyRequest().denyAll()
                );
        return http.build();
    }

    /** ADMIN automatically has every permission MANAGER has (D-014). SUPER_ADMIN is NOT above ADMIN: different area. */
    @Bean
    static RoleHierarchy roleHierarchy() {
        return RoleHierarchyImpl.fromHierarchy("ROLE_ADMIN > ROLE_MANAGER");
    }

    /**
     * BCrypt with cost 12 = 2^12 rounds, roughly 0.2-0.3 s per hash. Slow ON PURPOSE: a stolen hash database
     * becomes very expensive to brute-force. The default is 10; 12 is a common production choice.
     */
    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }
}
