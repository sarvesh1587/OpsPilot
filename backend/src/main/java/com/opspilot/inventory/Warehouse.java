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

@Getter
@Entity
@Table(name = "warehouses")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Warehouse extends BaseEntity {

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(nullable = false, length = 30)
    private String code;

    @Column(nullable = false, length = 150)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private WarehouseType type;

    @Column(length = 300)
    private String address;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private WarehouseStatus status;

    public static Warehouse create(UUID tenantId, String code, String name, WarehouseType type, String address) {
        Warehouse w = new Warehouse();
        w.tenantId = Objects.requireNonNull(tenantId);
        w.update(code, name, type, address, WarehouseStatus.ACTIVE);
        return w;
    }

    public void update(String code, String name, WarehouseType type, String address, WarehouseStatus status) {
        this.code = code.trim();
        this.name = name.trim();
        this.type = Objects.requireNonNull(type);
        this.address = address;
        this.status = Objects.requireNonNull(status);
    }

    public boolean isActive() {
        return status == WarehouseStatus.ACTIVE;
    }
}
