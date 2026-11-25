package com.opspilot.inventory.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import com.opspilot.inventory.WarehouseStatus;
import com.opspilot.inventory.WarehouseType;

public record UpdateWarehouseRequest(
        @NotBlank @Size(max = 30) @Pattern(regexp = "[A-Za-z0-9._-]+", message = "letters, digits and . _ - only")
        String code,
        @NotBlank @Size(max = 150) String name,
        @NotNull WarehouseType type,
        @Size(max = 300) String address,
        @NotNull WarehouseStatus status,
        @NotNull @PositiveOrZero Long version) {
}
