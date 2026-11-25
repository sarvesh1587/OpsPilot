package com.opspilot.user;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Public, read-only API of the user module for other modules. Employees only (never CUSTOMER logins). */
@Service
@Transactional(propagation = Propagation.MANDATORY, readOnly = true)
public class EmployeeDirectory {

    private final TenantUserRepository users;

    EmployeeDirectory(TenantUserRepository users) {
        this.users = users;
    }

    /** id -> employee, for the ids that are employees of this organization. Unknown/foreign ids are simply absent. */
    public Map<UUID, EmployeeRef> findAll(UUID tenantId, Collection<UUID> userIds) {
        if (userIds.isEmpty()) {
            return Map.of();
        }
        return users.findByTenantIdAndRoleInAndIdIn(tenantId, EmployeeService.EMPLOYEE_ROLES, userIds).stream()
                .map(EmployeeRef::from)
                .collect(Collectors.toMap(EmployeeRef::id, Function.identity()));
    }
}
