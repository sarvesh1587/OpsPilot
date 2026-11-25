package com.opspilot.user;

import java.time.Instant;
import java.util.UUID;

/**
 * Read-only view of a login user that the user module hands to OTHER modules (the customer module, later
 * technician screens). Other modules never get the User entity itself, so they can't change it behind our back.
 */
public record LoginAccount(
        UUID id,
        String fullName,
        String email,
        String phone,
        UserStatus status,
        Instant lastLoginAt,
        Instant createdAt,
        long version) {

    static LoginAccount from(User user) {
        return new LoginAccount(user.getId(), user.getFullName(), user.getEmail(), user.getPhone(), user.getStatus(),
                user.getLastLoginAt(), user.getCreatedAt(), user.getVersion());
    }
}
