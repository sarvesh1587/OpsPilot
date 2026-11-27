package com.opspilot.inventory;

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

/** A company the organization buys parts from. */
@Getter
@Entity
@Table(name = "suppliers")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Supplier extends BaseEntity {

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(nullable = false, length = 150)
    private String name;

    @Column(name = "contact_name", length = 150)
    private String contactName;

    @Column(length = 254)
    private String email;

    @Column(length = 30)
    private String phone;

    @Column(length = 300)
    private String address;

    @Column(name = "tax_id", length = 30)
    private String taxId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SupplierStatus status;

    public static Supplier create(UUID tenantId, String name, String contactName, String email, String phone,
                                  String address, String taxId) {
        Supplier s = new Supplier();
        s.tenantId = Objects.requireNonNull(tenantId);
        s.update(name, contactName, email, phone, address, taxId, SupplierStatus.ACTIVE);
        return s;
    }

    public void update(String name, String contactName, String email, String phone, String address, String taxId,
                       SupplierStatus status) {
        this.name = name.trim();
        this.contactName = blankToNull(contactName);
        this.email = blankToNull(email);
        this.phone = blankToNull(phone);
        this.address = blankToNull(address);
        this.taxId = blankToNull(taxId);
        this.status = Objects.requireNonNull(status);
    }

    public boolean isActive() {
        return status == SupplierStatus.ACTIVE;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
