package com.opspilot.inventory.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.opspilot.inventory.InventoryItem;
import com.opspilot.inventory.ItemStatus;
import com.opspilot.inventory.MovementType;
import com.opspilot.inventory.Warehouse;
import com.opspilot.inventory.WarehouseStatus;
import com.opspilot.inventory.WarehouseType;

/** Response shapes of the inventory module. */
public final class InventoryViews {

    private InventoryViews() {
    }

    public record ItemResponse(UUID id, String sku, String name, String unit, BigDecimal unitPrice,
                               BigDecimal reorderLevel, ItemStatus status, Instant createdAt, Instant updatedAt,
                               long version) {
        public static ItemResponse from(InventoryItem i) {
            return new ItemResponse(i.getId(), i.getSku(), i.getName(), i.getUnit(), i.getUnitPrice(),
                    i.getReorderLevel(), i.getStatus(), i.getCreatedAt(), i.getUpdatedAt(), i.getVersion());
        }
    }

    public record WarehouseResponse(UUID id, String code, String name, WarehouseType type, String address,
                                    WarehouseStatus status, Instant createdAt, Instant updatedAt, long version) {
        public static WarehouseResponse from(Warehouse w) {
            return new WarehouseResponse(w.getId(), w.getCode(), w.getName(), w.getType(), w.getAddress(),
                    w.getStatus(), w.getCreatedAt(), w.getUpdatedAt(), w.getVersion());
        }
    }

    public record Ref(UUID id, String code, String name) {
    }

    public record StockLevel(Ref warehouse, Ref item, String unit, BigDecimal quantity, BigDecimal reorderLevel,
                             boolean lowStock, Instant updatedAt) {
    }

    public record Movement(UUID id, MovementType type, Ref warehouse, Ref item, BigDecimal quantityChange,
                           BigDecimal balanceAfter, UUID workOrderId, UUID transferId, String note, UUID createdBy,
                           Instant createdAt) {
    }

    /** Result of a receipt/adjustment/transfer: the ledger rows written. */
    public record StockChange(List<Movement> movements) {
    }

    public record PartUsed(Ref item, String unit, BigDecimal quantity, BigDecimal unitPrice, BigDecimal lineTotal) {
    }

    /** Net parts on a job (issued minus returned). total = sum of quantity * current unit price. */
    public record JobParts(UUID workOrderId, String reference, List<PartUsed> parts, BigDecimal total) {
    }
}
