package com.opspilot.inventory.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import com.opspilot.inventory.SupplierStatus;

/** Request bodies of the purchasing endpoints (API section 12a). */
public final class PurchasingRequests {

    private PurchasingRequests() {
    }

    public record SupplierBody(@NotBlank @Size(max = 150) String name, @Size(max = 150) String contactName,
                               @Email @Size(max = 254) String email, @Size(max = 30) String phone,
                               @Size(max = 300) String address, @Size(max = 30) String taxId) {
    }

    public record UpdateSupplier(@NotBlank @Size(max = 150) String name, @Size(max = 150) String contactName,
                                 @Email @Size(max = 254) String email, @Size(max = 30) String phone,
                                 @Size(max = 300) String address, @Size(max = 30) String taxId,
                                 @NotNull SupplierStatus status, @NotNull @PositiveOrZero Long version) {
    }

    public record Line(@NotNull UUID itemId,
                       @NotNull @Positive @DecimalMax("1000000") @Digits(integer = 7, fraction = 3) BigDecimal quantity,
                       @NotNull @DecimalMin("0") @DecimalMax("9999999999") @Digits(integer = 10, fraction = 2)
                       BigDecimal unitCost) {
    }

    public record Order(@NotNull UUID supplierId, @NotNull UUID warehouseId,
                        @NotBlank @Pattern(regexp = "^[A-Z]{3}$") String currency, LocalDate expectedOn,
                        @Size(max = 2000) String notes, @NotEmpty @Size(max = 100) List<@Valid Line> lines) {
    }

    public record UpdateOrder(@NotNull UUID supplierId, @NotNull UUID warehouseId,
                              @NotBlank @Pattern(regexp = "^[A-Z]{3}$") String currency, LocalDate expectedOn,
                              @Size(max = 2000) String notes, @NotEmpty @Size(max = 100) List<@Valid Line> lines,
                              @NotNull @PositiveOrZero Long version) {
    }

    public record ReceiptLine(@NotNull UUID lineId,
                              @NotNull @Positive @DecimalMax("1000000") @Digits(integer = 7, fraction = 3)
                              BigDecimal quantity) {
    }

    /** Goods that arrived (all or part of the order). Lines with nothing delivered are simply left out. */
    public record Receipt(@NotEmpty @Size(max = 100) List<@Valid ReceiptLine> lines, @Size(max = 500) String note) {
    }

    public record Version(@NotNull @PositiveOrZero Long version) {
    }
}
