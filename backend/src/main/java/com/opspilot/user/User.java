package com.opspilot.user;

import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import com.opspilot.common.persistence.BaseEntity;

/**
 * Anyone who can log in. A CUSTOMER-role user is a LOGIN of a customer business; the customer record
 * itself lives in the customer module (Milestone 5).
 *
 * Invariant (also enforced by ck_users_tenant_matches_role in the DB):
 *   role == SUPER_ADMIN  <=>  tenantId == null
 * The two factory methods make it impossible to build a User that breaks it.
 */
@Getter
@Entity
@Table(name = "users")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class User extends BaseEntity {

    /** Plain UUID, not @ManyToOne Tenant (D-018). Never changes after creation. */
    @Column(name = "tenant_id", updatable = false)
    private UUID tenantId;

    @Column(nullable = false, length = 254)
    private String email;

    /** BCrypt hash. The raw password never reaches this class. NULL only while status is INVITED. */
    @Column(name = "password_hash", nullable = false, length = 100)
    private String passwordHash;

    @Column(name = "full_name", nullable = false, length = 150)
    private String fullName;

    @Column(length = 30)
    private String phone;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private UserRole role;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private UserStatus status;

    @Column(name = "last_login_at")
    private Instant lastLoginAt;

    /** Screen language the user chose: "en" or "hi" (D-080). */
    @Column(nullable = false, length = 5)
    private String language = "en";

    private User(UUID tenantId, String email, String passwordHash, String fullName, UserRole role,
                 UserStatus status) {
        this.tenantId = tenantId;
        this.email = normalizeEmail(email);
        this.passwordHash = passwordHash;
        this.fullName = fullName;
        this.role = role;
        this.status = status;
    }

    /** ADMIN, MANAGER, TECHNICIAN or CUSTOMER inside one organization. */
    public static User createTenantUser(UUID tenantId, String email, String passwordHash,
                                        String fullName, UserRole role) {
        requireTenantRole(tenantId, role);
        return new User(tenantId, email, Objects.requireNonNull(passwordHash, "passwordHash"), fullName, role,
                UserStatus.ACTIVE);
    }

    /**
     * Tenant user who has been invited but has not chosen a password yet (D-022).
     * Cannot log in until {@link #acceptInvitation(String)} is called.
     */
    public static User createInvitedTenantUser(UUID tenantId, String email, String fullName, UserRole role) {
        requireTenantRole(tenantId, role);
        return new User(tenantId, email, null, fullName, role, UserStatus.INVITED);
    }

    /** Platform operator: no tenant. */
    public static User createSuperAdmin(String email, String passwordHash, String fullName) {
        return new User(null, email, Objects.requireNonNull(passwordHash, "passwordHash"), fullName,
                UserRole.SUPER_ADMIN, UserStatus.ACTIVE);
    }

    private static void requireTenantRole(UUID tenantId, UserRole role) {
        Objects.requireNonNull(tenantId, "tenantId is required for tenant users");
        if (role.isPlatformRole()) {
            throw new IllegalArgumentException("SUPER_ADMIN cannot belong to a tenant");
        }
    }

    public boolean isInvited() {
        return status == UserStatus.INVITED;
    }

    /** Invited user sets their first password and becomes ACTIVE. */
    public void acceptInvitation(String passwordHash) {
        if (status != UserStatus.INVITED) {
            throw new IllegalStateException("Only INVITED users can accept an invitation");
        }
        this.passwordHash = Objects.requireNonNull(passwordHash, "passwordHash");
        this.status = UserStatus.ACTIVE;
    }

    public boolean isActive() {
        return status == UserStatus.ACTIVE;
    }

    public void disable() {
        this.status = UserStatus.DISABLED;
    }

    public void enable() {
        if (status == UserStatus.INVITED) {
            throw new IllegalStateException("An INVITED user becomes active by accepting the invitation");
        }
        this.status = UserStatus.ACTIVE;
    }

    /** Tenant users only move between tenant roles; nobody becomes SUPER_ADMIN through this. */
    public void changeRole(UserRole newRole) {
        if (newRole.isPlatformRole() || role.isPlatformRole()) {
            throw new IllegalArgumentException("SUPER_ADMIN role cannot be assigned or removed here");
        }
        this.role = newRole;
    }

    public void changePasswordHash(String newPasswordHash) {
        this.passwordHash = Objects.requireNonNull(newPasswordHash, "newPasswordHash");
    }

    public void recordSuccessfulLogin(Instant at) {
        this.lastLoginAt = at;
    }

    public void changeLanguage(String language) {
        this.language = language;
    }

    public void updateProfile(String fullName, String phone) {
        this.fullName = fullName;
        this.phone = phone;
    }

    /** Emails are stored lower-case (ck_users_email_lower). Use this for lookups too. */
    public static String normalizeEmail(String email) {
        return email == null ? null : email.trim().toLowerCase(Locale.ROOT);
    }
}
