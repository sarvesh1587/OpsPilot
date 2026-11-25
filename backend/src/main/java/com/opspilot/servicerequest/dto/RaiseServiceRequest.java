package com.opspilot.servicerequest.dto;

import java.time.LocalDate;
import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import com.opspilot.servicerequest.ServiceRequestPriority;

/** Customer portal: no customerId field, the customer comes from the caller's login. assetId is optional. */
public record RaiseServiceRequest(
        UUID assetId,
        @NotBlank @Size(max = 150) String title,
        @NotBlank @Size(max = 4000) String description,
        @NotNull ServiceRequestPriority priority,
        LocalDate preferredDate) {
}
