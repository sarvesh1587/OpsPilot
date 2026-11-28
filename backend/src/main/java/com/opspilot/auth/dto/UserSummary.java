package com.opspilot.auth.dto;

import java.util.UUID;

import com.opspilot.tenant.Tenant;
import com.opspilot.user.User;
import com.opspilot.user.UserRole;

/** What the frontend needs about the logged-in user. A DTO, so passwordHash/version can never leak. */
public record UserSummary(UUID id, String fullName, String email, UserRole role, TenantSummary tenant, String language) {

    public static UserSummary of(User user, Tenant tenantOrNull) {
        return new UserSummary(user.getId(), user.getFullName(), user.getEmail(), user.getRole(),
                tenantOrNull == null ? null : new TenantSummary(tenantOrNull.getId(), tenantOrNull.getCode(),
                        tenantOrNull.getName(), tenantOrNull.getTimeZone()), user.getLanguage());
    }

    /** timeZone (IANA id) lets the UI show and enter times in the organization's local time (Milestone 19). */
    public record TenantSummary(UUID id, String code, String name, String timeZone) {
    }
}
