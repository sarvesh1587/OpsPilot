package com.opspilot.workorder.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Decline (technician) or cancel (staff, with version in CancelWorkOrderRequest). */
public record ReasonRequest(@NotBlank @Size(max = 1000) String reason) {
}
