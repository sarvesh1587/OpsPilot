package com.opspilot.customer;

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
 * A client of the service organization: the business or household that owns the equipment we service.
 * Tenant-owned. Never deleted (invoices and work orders will point at it); deactivated instead.
 */
@Getter
@Entity
@Table(name = "customers")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Customer extends BaseEntity {

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private CustomerType type;

    @Column(nullable = false, length = 150)
    private String name;

    @Column(length = 254)
    private String email;

    @Column(length = 30)
    private String phone;

    @Column(name = "address_line1", length = 200)
    private String addressLine1;

    @Column(name = "address_line2", length = 200)
    private String addressLine2;

    @Column(length = 100)
    private String city;

    @Column(length = 100)
    private String state;

    @Column(name = "postal_code", length = 20)
    private String postalCode;

    @Column(name = "country_code", length = 2)
    private String countryCode;

    /** Site pin set on the office map (D-081); both or neither. */
    @Column(precision = 8, scale = 6)
    private java.math.BigDecimal latitude;

    @Column(precision = 9, scale = 6)
    private java.math.BigDecimal longitude;

    /** GSTIN or other tax number, printed on business invoices (D-076). */
    @Column(name = "tax_id", length = 30)
    private String taxId;

    @Column(length = 2000)
    private String notes;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private CustomerStatus status;

    private Customer(UUID tenantId) {
        this.tenantId = Objects.requireNonNull(tenantId, "tenantId");
        this.status = CustomerStatus.ACTIVE;
    }

    /** Every new customer starts ACTIVE. */
    public static Customer create(UUID tenantId, Details details) {
        Customer customer = new Customer(tenantId);
        customer.update(details);
        return customer;
    }

    /** Full replacement of the editable fields (PUT semantics). */
    public void update(Details details) {
        this.type = Objects.requireNonNull(details.type(), "type");
        this.name = details.name().trim();
        this.email = details.email() == null ? null : details.email().trim().toLowerCase(Locale.ROOT);
        this.phone = details.phone();
        this.addressLine1 = details.addressLine1();
        this.addressLine2 = details.addressLine2();
        this.city = details.city();
        this.state = details.state();
        this.postalCode = details.postalCode();
        this.countryCode = details.countryCode() == null ? null : details.countryCode().toUpperCase(Locale.ROOT);
        this.taxId = details.taxId() == null || details.taxId().isBlank() ? null
                : details.taxId().trim().toUpperCase(Locale.ROOT);
        this.notes = details.notes();
    }

    /** Pins the site on the map, or removes the pin with two nulls. */
    public void moveTo(java.math.BigDecimal latitude, java.math.BigDecimal longitude) {
        if ((latitude == null) != (longitude == null)) {
            throw new IllegalArgumentException("latitude and longitude go together");
        }
        this.latitude = latitude;
        this.longitude = longitude;
    }

    public java.math.BigDecimal getLatitude() {
        return latitude;
    }

    public java.math.BigDecimal getLongitude() {
        return longitude;
    }

    public boolean isActive() {
        return status == CustomerStatus.ACTIVE;
    }

    public void deactivate() {
        this.status = CustomerStatus.INACTIVE;
    }

    public void activate() {
        this.status = CustomerStatus.ACTIVE;
    }

    /** The editable fields, in one value so create and update can't drift apart. */
    public record Details(CustomerType type, String name, String email, String phone, String addressLine1,
                          String addressLine2, String city, String state, String postalCode, String countryCode,
                          String notes, String taxId) {
    }
}
