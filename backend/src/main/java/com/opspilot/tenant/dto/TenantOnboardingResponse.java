package com.opspilot.tenant.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * 201 response of "create organization". adminInvitation.setupUrl is shown ONLY here, once: the SUPER_ADMIN sends
 * it to the new admin (by email automatically once Spring Mail is added).
 */
public record TenantOnboardingResponse(TenantResponse tenant, AdminInvitation adminInvitation) {

    public record AdminInvitation(UUID userId, String email, String setupUrl, Instant expiresAt) {
    }
}
