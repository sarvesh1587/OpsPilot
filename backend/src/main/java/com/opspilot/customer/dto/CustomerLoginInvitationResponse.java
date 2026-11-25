package com.opspilot.customer.dto;

import java.time.Instant;

import com.opspilot.user.LoginAccount;

/** setupUrl contains a one-time secret: shown once, never stored in plain text (D-022). */
public record CustomerLoginInvitationResponse(LoginAccount login, Invitation invitation) {

    public record Invitation(String setupUrl, Instant expiresAt) {
    }
}
