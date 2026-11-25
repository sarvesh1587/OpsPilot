package com.opspilot.user.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

/** Body of state-change actions (disable/enable): just the version the client last saw. */
public record VersionRequest(@NotNull @PositiveOrZero Long version) {
}
