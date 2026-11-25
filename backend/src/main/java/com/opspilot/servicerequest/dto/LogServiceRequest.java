package com.opspilot.servicerequest.dto;

import java.time.LocalDate;
import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import com.opspilot.servicerequest.ServiceRequestPriority;

/** Staff log a request on the customer's behalf (phone call, email). */
public record LogServiceRequest(
        @NotNull UUID customerId,
        UUID assetId,
        @NotBlank @Size(max = 150) String title,
        @NotBlank @Size(max = 4000) String description,
        @NotNull ServiceRequestPriority priority,
        LocalDate preferredDate) {
}
