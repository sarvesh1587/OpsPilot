package com.opspilot.inventory;

import java.math.BigDecimal;
import java.util.UUID;

/** Stock of an item in a warehouse just fell to or below its reorder level (published once per crossing). */
public record LowStockEvent(UUID tenantId, UUID warehouseId, String warehouseCode, UUID itemId, String sku,
                            String itemName, BigDecimal quantity, BigDecimal reorderLevel) {
}
