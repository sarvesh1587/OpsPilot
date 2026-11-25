package com.opspilot.workorder.dto;

import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record AssignTechniciansRequest(@NotEmpty @Size(max = 10) List<@NotNull UUID> technicianIds) {
}
