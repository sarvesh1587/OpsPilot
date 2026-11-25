package com.opspilot.asset;

import java.time.LocalDate;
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
 * A piece of equipment the organization services at a customer (AC unit, lift, generator).
 * customerId is a plain UUID (D-018); the composite FK fk_assets_customer guarantees same-tenant.
 */
@Getter
@Entity
@Table(name = "assets")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Asset extends BaseEntity {

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "customer_id", nullable = false)
    private UUID customerId;

    @Column(nullable = false, length = 150)
    private String name;

    @Column(nullable = false, length = 60)
    private String category;

    @Column(length = 100)
    private String manufacturer;

    @Column(length = 100)
    private String model;

    @Column(name = "serial_number", length = 100)
    private String serialNumber;

    @Column(name = "installed_on")
    private LocalDate installedOn;

    @Column(name = "warranty_expires_on")
    private LocalDate warrantyExpiresOn;

    @Column(length = 300)
    private String location;

    @Column(length = 2000)
    private String notes;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AssetStatus status;

    private Asset(UUID tenantId) {
        this.tenantId = Objects.requireNonNull(tenantId, "tenantId");
        this.status = AssetStatus.ACTIVE;
    }

    public static Asset create(UUID tenantId, Details details) {
        Asset asset = new Asset(tenantId);
        asset.update(details);
        return asset;
    }

    /** Full replacement of editable fields. Changing customerId = the unit was sold / moved to another customer. */
    public void update(Details d) {
        if (d.installedOn() != null && d.warrantyExpiresOn() != null && d.warrantyExpiresOn().isBefore(d.installedOn())) {
            throw new IllegalArgumentException("warrantyExpiresOn is before installedOn");
        }
        this.customerId = Objects.requireNonNull(d.customerId(), "customerId");
        this.name = d.name().trim();
        this.category = d.category().trim();
        this.manufacturer = d.manufacturer();
        this.model = d.model();
        this.serialNumber = d.serialNumber() == null || d.serialNumber().isBlank() ? null : d.serialNumber().trim();
        this.installedOn = d.installedOn();
        this.warrantyExpiresOn = d.warrantyExpiresOn();
        this.location = d.location();
        this.notes = d.notes();
    }

    public boolean isActive() {
        return status == AssetStatus.ACTIVE;
    }

    public void retire() {
        this.status = AssetStatus.RETIRED;
    }

    public void reactivate() {
        this.status = AssetStatus.ACTIVE;
    }

    public record Details(UUID customerId, String name, String category, String manufacturer, String model,
                          String serialNumber, LocalDate installedOn, LocalDate warrantyExpiresOn, String location,
                          String notes) {
    }
}
