package com.opspilot.workorder.dto;

import java.time.OffsetDateTime;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

/**
 * Visit window. ISO-8601 with an offset, e.g. "2026-12-01T10:00:00+05:30" (the UI sends the organization's local
 * time with its offset); stored as an Instant (UTC).
 */
public record ScheduleRequest(@NotNull OffsetDateTime start, @NotNull OffsetDateTime end,
                              @NotNull @PositiveOrZero Long version) {
}
