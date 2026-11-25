package com.opspilot.tenant.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import com.opspilot.tenant.TenantStatus;

/**
 * @param version the version the client last saw. If someone changed the tenant since, we answer 409
 *                instead of silently overwriting their change.
 */
public record UpdateTenantStatusRequest(@NotNull TenantStatus status, @NotNull @PositiveOrZero Long version) {
}
