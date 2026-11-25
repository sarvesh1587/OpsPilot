package com.opspilot.workorder.dto;

import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Turn an APPROVED service request into a work order; customer, asset, title, description, priority are copied. */
public record ConvertServiceRequest(
        @NotNull UUID serviceRequestId,
        @Size(max = 10) List<@NotNull UUID> technicianIds) {
}
