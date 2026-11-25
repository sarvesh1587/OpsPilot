package com.opspilot.common.security;

import java.util.UUID;

import org.springframework.security.oauth2.jwt.Jwt;
import com.opspilot.user.UserRole;

/**
 * Who is calling, taken ONLY from a verified JWT (never from the request body or query string).
 * Every tenant-scoped feature will read tenantId from here.
 *
 * @param tenantId null for SUPER_ADMIN
 */
public record CurrentUser(UUID userId, UUID tenantId, UserRole role) {

    public static final String TENANT_CLAIM = "tid";
    public static final String ROLE_CLAIM = "role";

    static CurrentUser fromJwt(Jwt jwt) {
        String tenant = jwt.getClaimAsString(TENANT_CLAIM);
        return new CurrentUser(
                UUID.fromString(jwt.getSubject()),
                tenant == null ? null : UUID.fromString(tenant),
                UserRole.valueOf(jwt.getClaimAsString(ROLE_CLAIM)));
    }

    /**
     * The caller's tenant, for tenant-scoped features. A SUPER_ADMIN has none: tenant endpoints are protected
     * by tenant roles (ADMIN, MANAGER, ...) so this should never throw in practice; it is a second safety net.
     */
    public UUID requireTenantId() {
        if (tenantId == null) {
            throw new org.springframework.security.access.AccessDeniedException("This action requires an organization user");
        }
        return tenantId;
    }

    public boolean isSuperAdmin() {
        return role == UserRole.SUPER_ADMIN;
    }
}
