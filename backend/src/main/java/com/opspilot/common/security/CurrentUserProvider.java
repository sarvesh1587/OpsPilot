package com.opspilot.common.security;

import java.util.Optional;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import com.opspilot.common.exception.UnauthenticatedException;

/**
 * Reads the CurrentUser of this request from Spring Security's SecurityContext
 * (filled by the bearer-token filter after it verified the JWT signature and expiry).
 */
@Component
public class CurrentUserProvider {

    public Optional<CurrentUser> current() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof JwtAuthenticationToken jwtAuthentication) {
            return Optional.of(CurrentUser.fromJwt(jwtAuthentication.getToken()));
        }
        return Optional.empty();
    }

    /** For code paths that must never run anonymously. */
    public CurrentUser require() {
        return current().orElseThrow(() -> new UnauthenticatedException("Authentication is required"));
    }
}
