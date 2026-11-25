package com.opspilot.user.dto;

import java.time.Instant;

/** Returned when inviting or re-inviting: the employee plus the one-time setup link (shown once, D-022). */
public record EmployeeInvitationResponse(EmployeeResponse employee, Invitation invitation) {

    public record Invitation(String setupUrl, Instant expiresAt) {
    }
}
