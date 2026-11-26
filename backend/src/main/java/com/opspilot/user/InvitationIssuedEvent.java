package com.opspilot.user;

import java.time.Instant;
import java.util.UUID;

/**
 * Someone was invited (or re-invited) to set a password. Published inside the inviting transaction.
 * Deliberately carries NO token: listeners can't leak what they never get (D-057).
 */
public record InvitationIssuedEvent(UUID tenantId, UUID userId, String email, String fullName, Instant expiresAt) {
}
