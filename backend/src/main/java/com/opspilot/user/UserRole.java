package com.opspilot.user;

/**
 * One role per user (D-014). Matches CHECK constraint ck_users_role.
 * Order here has NO meaning (stored as text); the ADMIN > MANAGER hierarchy is configured in Spring Security.
 */
public enum UserRole {
    /** Platform operator. The only role without a tenant. */
    SUPER_ADMIN,
    ADMIN,
    MANAGER,
    TECHNICIAN,
    CUSTOMER;

    public boolean isPlatformRole() {
        return this == SUPER_ADMIN;
    }
}
