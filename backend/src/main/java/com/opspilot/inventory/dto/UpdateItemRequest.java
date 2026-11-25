package com.opspilot.inventory.dto;

import java.math.BigDecimal;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import com.opspilot.inventory.ItemStatus;

public record UpdateItemRequest(
        @NotBlank @Size(max = 60) @Pattern(regexp = "[A-Za-z0-9._/-]+", message = "letters, digits and . _ / - only")
        String sku,
        @NotBlank @Size(max = 150) String name,
        @NotBlank @Size(max = 20) String unit,
        @NotNull @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal unitPrice,
        @DecimalMin("0") @Digits(integer = 9, fraction = 3) BigDecimal reorderLevel,
        @NotNull ItemStatus status,
        @NotNull @PositiveOrZero Long version) {
}
