package com.opspilot.user;

import java.util.UUID;

/**
 * Published when a user is disabled. The user module doesn't know HOW sessions are stored; the auth module
 * listens and revokes refresh tokens. Events keep the dependency one-way (auth -> user), avoiding a cycle.
 */
public record UserDeactivatedEvent(UUID userId, UUID tenantId) {
}
