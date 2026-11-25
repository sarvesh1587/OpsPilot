package com.opspilot.tenant;

import java.util.Locale;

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
 * A service organization using OpsPilot (e.g. "Cool Air Services"). Platform-level: no tenant_id.
 *
 * No public setters: state changes go through methods with business names (suspend, activate, rename),
 * so the rules live in one place instead of being scattered across services.
 */
@Getter
@Entity
@Table(name = "tenants")
@NoArgsConstructor(access = AccessLevel.PROTECTED) // JPA needs a no-arg constructor; nobody else should use it
public class Tenant extends BaseEntity {

    /** Login organization code, lower-case, never changes after creation. */
    @Column(nullable = false, updatable = false, length = 40)
    private String code;

    @Column(nullable = false, length = 150)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TenantStatus status;

    /** IANA zone id, e.g. "Asia/Kolkata". Validated with ZoneId.of(...) in the service layer. */
    @Column(name = "time_zone", nullable = false, length = 64)
    private String timeZone;

    @Column(name = "contact_email", length = 254)
    private String contactEmail;

    @Column(name = "contact_phone", length = 30)
    private String contactPhone;

    private Tenant(String code, String name, String timeZone, String contactEmail, String contactPhone) {
        this.code = normalize(code);
        this.name = name;
        this.timeZone = timeZone;
        this.contactEmail = normalize(contactEmail);
        this.contactPhone = contactPhone;
        this.status = TenantStatus.ACTIVE;
    }

    /** The only way to create a tenant: every new organization starts ACTIVE. */
    public static Tenant register(String code, String name, String timeZone,
                                  String contactEmail, String contactPhone) {
        return new Tenant(code, name, timeZone, contactEmail, contactPhone);
    }

    public void suspend() {
        this.status = TenantStatus.SUSPENDED;
    }

    public void activate() {
        this.status = TenantStatus.ACTIVE;
    }

    public boolean isActive() {
        return status == TenantStatus.ACTIVE;
    }

    public void updateDetails(String name, String timeZone, String contactEmail, String contactPhone) {
        this.name = name;
        this.timeZone = timeZone;
        this.contactEmail = normalize(contactEmail);
        this.contactPhone = contactPhone;
    }

    private static String normalize(String value) {
        return value == null ? null : value.trim().toLowerCase(Locale.ROOT);
    }
}
