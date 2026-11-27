package com.opspilot.user;

import java.time.Duration;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * @param ttl      how long a reset link works (1 hour: short, because it bypasses the old password)
 * @param resetUrl frontend page that shows "choose a new password"; the token is appended as #token=...
 */
@Validated
@ConfigurationProperties("opspilot.password-reset")
public record PasswordResetProperties(@NotNull Duration ttl, @NotBlank String resetUrl) {
}
