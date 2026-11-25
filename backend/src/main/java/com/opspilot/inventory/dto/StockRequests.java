package com.opspilot.inventory.dto;

import java.math.BigDecimal;
import java.util.UUID;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** Bodies of the stock-changing endpoints. Quantities: at most 3 decimals (e.g. 2.5 metres of cable), max 1,000,000. */
public final class StockRequests {

    private StockRequests() {
    }

    public record Receipt(@NotNull UUID warehouseId, @NotNull UUID itemId,
                          @NotNull @Positive @DecimalMax("1000000") @Digits(integer = 7, fraction = 3) BigDecimal quantity,
                          @Size(max = 500) String note) {
    }

    /** Signed: -3 = three units lost/damaged, +2 = found in a stock count. A reason is mandatory (audit). */
    public record Adjustment(@NotNull UUID warehouseId, @NotNull UUID itemId,
                             @NotNull @DecimalMin("-1000000") @DecimalMax("1000000") @Digits(integer = 7, fraction = 3)
                             BigDecimal quantityChange,
                             @NotBlank @Size(max = 500) String reason) {
    }

    public record Transfer(@NotNull UUID fromWarehouseId, @NotNull UUID toWarehouseId, @NotNull UUID itemId,
                           @NotNull @Positive @DecimalMax("1000000") @Digits(integer = 7, fraction = 3) BigDecimal quantity,
                           @Size(max = 500) String note) {
    }

    /** Technician: parts used on (or returned from) their job. */
    public record PartsUse(@NotNull UUID warehouseId, @NotNull UUID itemId,
                           @NotNull @Positive @DecimalMax("1000000") @Digits(integer = 7, fraction = 3) BigDecimal quantity,
                           @Size(max = 500) String note) {
    }
}
