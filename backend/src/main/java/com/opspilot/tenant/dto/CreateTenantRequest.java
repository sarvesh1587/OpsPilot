package com.opspilot.tenant.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import com.opspilot.common.validation.ValidTimeZone;

/**
 * Register an organization and invite its first ADMIN. The code rule mirrors CHECK ck_tenants_code_format, so
 * bad input gets a friendly 400 here instead of a database error. (Upper-case input is lower-cased first.)
 */
public record CreateTenantRequest(
        @NotBlank
        @Pattern(regexp = "^[A-Za-z0-9][A-Za-z0-9-]{1,38}[A-Za-z0-9]$",
                message = "3-40 letters, digits or hyphens; must start and end with a letter or digit")
        String code,
        @NotBlank @Size(max = 150) String name,
        @NotBlank @ValidTimeZone String timeZone,
        @Email @Size(max = 254) String contactEmail,
        @Size(max = 30) String contactPhone,
        @NotNull @Valid AdminInvite admin) {

    /** @Valid above makes Bean Validation check the nested object too. */
    public record AdminInvite(
            @NotBlank @Size(max = 150) String fullName,
            @NotBlank @Email @Size(max = 254) String email) {
    }
}
