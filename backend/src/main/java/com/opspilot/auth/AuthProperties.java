package com.opspilot.auth;

import java.time.Duration;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Typed settings under "opspilot.auth" in application.yml.
 * @Validated makes the app FAIL AT STARTUP if the secret is missing or too short,
 * instead of failing later on the first login.
 *
 * @param jwtSecret          HMAC key, at least 32 characters (256 bits). Comes from the JWT_SECRET env variable.
 * @param issuer             value of the "iss" claim; tokens from any other issuer are rejected
 * @param accessTokenTtl     how long an access token lives (15 minutes)
 * @param refreshTokenTtl    how long a refresh token lives (7 days)
 * @param refreshCookieSecure send the cookie only over HTTPS. Browsers treat http://localhost as secure, so true works locally too.
 */
@Validated
@ConfigurationProperties(prefix = "opspilot.auth")
public record AuthProperties(
        @NotBlank @Size(min = 32, message = "must be at least 32 characters (256 bits)") String jwtSecret,
        @NotBlank String issuer,
        @NotNull Duration accessTokenTtl,
        @NotNull Duration refreshTokenTtl,
        boolean refreshCookieSecure) {
}
