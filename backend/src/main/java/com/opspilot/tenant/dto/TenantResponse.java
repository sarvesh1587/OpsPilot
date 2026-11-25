package com.opspilot.tenant.dto;

import java.time.Instant;
import java.util.UUID;

import com.opspilot.tenant.Tenant;
import com.opspilot.tenant.TenantStatus;

/** Tenant as seen by SUPER_ADMIN. "version" is returned so the client can send it back on updates (optimistic locking). */
public record TenantResponse(
        UUID id,
        String code,
        String name,
        TenantStatus status,
        String timeZone,
        String contactEmail,
        String contactPhone,
        Instant createdAt,
        Instant updatedAt,
        long version) {

    public static TenantResponse from(Tenant tenant) {
        return new TenantResponse(tenant.getId(), tenant.getCode(), tenant.getName(), tenant.getStatus(),
                tenant.getTimeZone(), tenant.getContactEmail(), tenant.getContactPhone(),
                tenant.getCreatedAt(), tenant.getUpdatedAt(), tenant.getVersion());
    }
}
