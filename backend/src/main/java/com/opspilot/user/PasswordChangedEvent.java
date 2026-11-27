package com.opspilot.user;

import java.util.UUID;

/** The password was changed or reset: every existing session of this user must end (D-072). */
public record PasswordChangedEvent(UUID userId) {
}
