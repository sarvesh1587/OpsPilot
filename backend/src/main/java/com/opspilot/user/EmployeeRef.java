package com.opspilot.user;

import java.util.UUID;

/** Minimal read-only view of an employee for other modules (work order assignment). */
public record EmployeeRef(UUID id, String fullName, String phone, UserRole role, UserStatus status) {

    public boolean isActiveTechnician() {
        return role == UserRole.TECHNICIAN && status == UserStatus.ACTIVE;
    }

    static EmployeeRef from(User user) {
        return new EmployeeRef(user.getId(), user.getFullName(), user.getPhone(), user.getRole(), user.getStatus());
    }
}
