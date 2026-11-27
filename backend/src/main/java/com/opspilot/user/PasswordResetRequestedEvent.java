package com.opspilot.user;

import java.util.UUID;

/** Someone asked for a reset link for this ACTIVE user. Carries no token: the email worker creates one (D-072). */
public record PasswordResetRequestedEvent(UUID tenantId, UUID userId, String email, String fullName) {
}
