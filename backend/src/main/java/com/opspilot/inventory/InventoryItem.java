package com.opspilot.inventory;

import java.math.BigDecimal;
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

/** A part or consumable in the catalog. Money as BigDecimal (never double): 0.1 + 0.2 must equal 0.3. */
@Getter
@Entity
@Table(name = "inventory_items")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class InventoryItem extends BaseEntity {

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(nullable = false, length = 60)
    private String sku;

    @Column(nullable = false, length = 150)
    private String name;

    @Column(nullable = false, length = 20)
    private String unit;

    @Column(name = "unit_price", nullable = false, precision = 12, scale = 2)
    private BigDecimal unitPrice;

    @Column(name = "reorder_level", nullable = false, precision = 14, scale = 3)
    private BigDecimal reorderLevel;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ItemStatus status;

    public static InventoryItem create(UUID tenantId, String sku, String name, String unit, BigDecimal unitPrice,
                                       BigDecimal reorderLevel) {
        InventoryItem item = new InventoryItem();
        item.tenantId = Objects.requireNonNull(tenantId);
        item.status = ItemStatus.ACTIVE;
        item.update(sku, name, unit, unitPrice, reorderLevel, ItemStatus.ACTIVE);
        return item;
    }

    public void update(String sku, String name, String unit, BigDecimal unitPrice, BigDecimal reorderLevel,
                       ItemStatus status) {
        this.sku = sku.trim();
        this.name = name.trim();
        this.unit = unit.trim();
        this.unitPrice = unitPrice;
        this.reorderLevel = reorderLevel == null ? BigDecimal.ZERO : reorderLevel;
        this.status = Objects.requireNonNull(status);
    }

    public boolean isActive() {
        return status == ItemStatus.ACTIVE;
    }
}
