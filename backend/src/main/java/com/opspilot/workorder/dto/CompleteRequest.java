package com.opspilot.workorder.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** What was done; the customer sees it. */
public record CompleteRequest(@NotBlank @Size(max = 4000) String notes) {
}
