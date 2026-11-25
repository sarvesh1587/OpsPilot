package com.opspilot.customer.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

/** Body of state-change actions (activate, disable...): the version the client last saw. */
public record VersionRequest(@NotNull @PositiveOrZero Long version) {
}
