package com.opspilot.workorder.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

public record VersionBody(@NotNull @PositiveOrZero Long version) {
}
