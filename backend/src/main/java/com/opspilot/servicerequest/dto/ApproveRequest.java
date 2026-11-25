package com.opspilot.servicerequest.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import com.opspilot.servicerequest.ServiceRequestPriority;

/** priority is optional: set it to correct the customer's choice. */
public record ApproveRequest(@NotNull @PositiveOrZero Long version, ServiceRequestPriority priority) {
}
