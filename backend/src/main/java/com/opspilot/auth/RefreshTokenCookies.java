package com.opspilot.auth;

import java.time.Duration;

import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

/** Builds the refresh-token cookie with every security attribute in one place (D-016). */
@Component
class RefreshTokenCookies {

    static final String NAME = "opspilot_refresh";
    /** Browser sends the cookie ONLY to /api/v1/auth/** (refresh, logout), never to business APIs. */
    static final String PATH = "/api/v1/auth";

    private final AuthProperties properties;

    RefreshTokenCookies(AuthProperties properties) {
        this.properties = properties;
    }

    ResponseCookie create(String rawToken) {
        return base(rawToken).maxAge(properties.refreshTokenTtl()).build();
    }

    /** Same name + path with Max-Age=0 tells the browser to delete it. */
    ResponseCookie clear() {
        return base("").maxAge(Duration.ZERO).build();
    }

    private ResponseCookie.ResponseCookieBuilder base(String value) {
        return ResponseCookie.from(NAME, value)
                .httpOnly(true)                              // JavaScript cannot read it -> XSS can't steal it
                .secure(properties.refreshCookieSecure())    // HTTPS only
                .sameSite("Strict")                          // not sent on requests started by other sites -> CSRF
                .path(PATH);
    }
}
