package com.opspilot.workorder.dto;

import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import com.opspilot.workorder.WorkOrderPriority;

/** A planned job with no service request (e.g. quarterly maintenance). technicianIds optional. */
public record CreateWorkOrderRequest(
        @NotNull UUID customerId,
        UUID assetId,
        @NotBlank @Size(max = 150) String title,
        @NotBlank @Size(max = 4000) String description,
        @NotNull WorkOrderPriority priority,
        @Size(max = 10) List<@NotNull UUID> technicianIds) {
}
