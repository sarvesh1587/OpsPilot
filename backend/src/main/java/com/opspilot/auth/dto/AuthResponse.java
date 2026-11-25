package com.opspilot.auth.dto;

/** Body of login and refresh responses. The refresh token is NOT here: it travels only in the HttpOnly cookie. */
public record AuthResponse(String accessToken, String tokenType, long expiresIn, UserSummary user) {

    public static AuthResponse bearer(String accessToken, long expiresIn, UserSummary user) {
        return new AuthResponse(accessToken, "Bearer", expiresIn, user);
    }
}
