package com.opspilot.workorder.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import com.opspilot.workorder.WorkOrderPriority;

public record UpdateWorkOrderRequest(
        @NotBlank @Size(max = 150) String title,
        @NotBlank @Size(max = 4000) String description,
        @NotNull WorkOrderPriority priority,
        @NotNull @PositiveOrZero Long version) {
}
