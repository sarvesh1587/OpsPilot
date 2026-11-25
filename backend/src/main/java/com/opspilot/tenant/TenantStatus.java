package com.opspilot.tenant;

/** Stored as text (EnumType.STRING). Matches CHECK constraint ck_tenants_status. */
public enum TenantStatus {
    ACTIVE,
    /** Nobody in the organization can log in or refresh a token. */
    SUSPENDED
}
