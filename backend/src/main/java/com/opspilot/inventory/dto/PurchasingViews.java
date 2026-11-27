package com.opspilot.inventory.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.opspilot.inventory.PurchaseOrderStatus;
import com.opspilot.inventory.Supplier;
import com.opspilot.inventory.SupplierStatus;
import com.opspilot.inventory.dto.InventoryViews.Ref;

/** Response shapes of purchasing. */
public final class PurchasingViews {

    private PurchasingViews() {
    }

    public record SupplierResponse(UUID id, String name, String contactName, String email, String phone,
                                   String address, String taxId, SupplierStatus status, Instant createdAt,
                                   Instant updatedAt, long version) {
        public static SupplierResponse from(Supplier s) {
            return new SupplierResponse(s.getId(), s.getName(), s.getContactName(), s.getEmail(), s.getPhone(),
                    s.getAddress(), s.getTaxId(), s.getStatus(), s.getCreatedAt(), s.getUpdatedAt(), s.getVersion());
        }
    }

    public record SupplierRef(UUID id, String name) {
    }

    public record OrderSummary(UUID id, String number, SupplierRef supplier, Ref warehouse, PurchaseOrderStatus status,
                               String currency, BigDecimal total, LocalDate expectedOn, Instant orderedAt,
                               Instant createdAt) {
    }

    public record OrderLine(UUID id, Ref item, String unit, BigDecimal quantityOrdered, BigDecimal quantityReceived,
                            BigDecimal remaining, BigDecimal unitCost, BigDecimal lineTotal) {
    }

    public record OrderDetail(UUID id, String number, SupplierRef supplier, Ref warehouse, PurchaseOrderStatus status,
                              String currency, BigDecimal total, LocalDate expectedOn, String notes,
                              List<OrderLine> lines, Instant orderedAt, Instant cancelledAt, Instant createdAt,
                              Instant updatedAt, long version) {
    }

    /**
     * An item at or below its reorder level in a warehouse. onOrder = still to arrive on open POs for that warehouse;
     * suggested = enough to get back to twice the reorder level, counting what is already on order.
     */
    public record ReorderSuggestion(Ref warehouse, Ref item, String unit, BigDecimal quantity, BigDecimal reorderLevel,
                                    BigDecimal onOrder, BigDecimal suggested, BigDecimal lastUnitCost) {
    }
}
