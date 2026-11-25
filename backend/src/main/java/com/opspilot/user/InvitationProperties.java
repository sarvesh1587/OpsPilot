package com.opspilot.user;

import java.time.Duration;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Settings under "opspilot.invitations".
 *
 * @param ttl       how long a link stays valid (72 hours)
 * @param acceptUrl frontend page that reads the token and asks for a password, e.g. http://localhost:5173/accept-invitation
 */
@Validated
@ConfigurationProperties(prefix = "opspilot.invitations")
public record InvitationProperties(@NotNull Duration ttl, @NotBlank String acceptUrl) {
}
