package com.opspilot.inventory;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.UuidGenerator;

/**
 * One line of the stock ledger. @Immutable: Hibernate never issues an UPDATE for it; the database trigger
 * trg_stock_movements_append_only refuses UPDATE and DELETE from anyone else.
 */
@Getter
@Entity
@Immutable
@Table(name = "stock_movements")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class StockMovement {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "warehouse_id", nullable = false)
    private UUID warehouseId;

    @Column(name = "item_id", nullable = false)
    private UUID itemId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private MovementType type;

    @Column(name = "quantity_change", nullable = false, precision = 14, scale = 3)
    private BigDecimal quantityChange;

    @Column(name = "balance_after", nullable = false, precision = 14, scale = 3)
    private BigDecimal balanceAfter;

    @Column(name = "work_order_id")
    private UUID workOrderId;

    @Column(name = "transfer_id")
    private UUID transferId;

    @Column(length = 500)
    private String note;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "created_by", nullable = false)
    private UUID createdBy;

    StockMovement(UUID tenantId, UUID warehouseId, UUID itemId, MovementType type, BigDecimal quantityChange,
                  BigDecimal balanceAfter, UUID workOrderId, UUID transferId, String note, Instant createdAt,
                  UUID createdBy) {
        this.tenantId = tenantId;
        this.warehouseId = warehouseId;
        this.itemId = itemId;
        this.type = type;
        this.quantityChange = quantityChange;
        this.balanceAfter = balanceAfter;
        this.workOrderId = workOrderId;
        this.transferId = transferId;
        this.note = note;
        this.createdAt = createdAt;
        this.createdBy = createdBy;
    }
}
