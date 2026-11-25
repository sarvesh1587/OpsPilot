package com.opspilot.user;

import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.opspilot.common.exception.BusinessRuleViolationException;
import com.opspilot.common.exception.ConflictException;
import com.opspilot.common.exception.InvalidRequestException;
import com.opspilot.common.exception.ResourceNotFoundException;
import com.opspilot.common.security.CurrentUser;
import com.opspilot.common.security.CurrentUserProvider;
import com.opspilot.common.web.PageResponse;
import com.opspilot.common.web.Pageables;
import com.opspilot.user.dto.EmployeeInvitationResponse;
import com.opspilot.user.dto.EmployeeResponse;
import com.opspilot.user.dto.InviteEmployeeRequest;
import com.opspilot.user.dto.UpdateEmployeeRequest;

/**
 * An organization's ADMIN manages its employees (ADMIN, MANAGER, TECHNICIAN).
 *
 * TENANT RULE: every method reads tenantId from the caller's JWT (CurrentUserProvider) and passes it to
 * TenantUserRepository, which has no unscoped methods. A user id from another organization is simply "not found".
 * Role checks (@PreAuthorize) live on the controller.
 */
@Service
public class EmployeeService {

    static final Set<UserRole> EMPLOYEE_ROLES = EnumSet.of(UserRole.ADMIN, UserRole.MANAGER, UserRole.TECHNICIAN);
    private static final Set<String> SORTABLE = Set.of("fullName", "email", "role", "status", "createdAt");
    private static final Sort DEFAULT_SORT = Sort.by("fullName");

    private final TenantUserRepository users;
    private final UserInvitationService invitations;
    private final CurrentUserProvider currentUserProvider;
    private final ApplicationEventPublisher events;

    public EmployeeService(TenantUserRepository users, UserInvitationService invitations,
                           CurrentUserProvider currentUserProvider, ApplicationEventPublisher events) {
        this.users = users;
        this.invitations = invitations;
        this.currentUserProvider = currentUserProvider;
        this.events = events;
    }

    @Transactional
    public EmployeeInvitationResponse invite(InviteEmployeeRequest request) {
        UUID tenantId = currentUserProvider.require().requireTenantId();
        requireEmployeeRole(request.role());

        UserInvitationService.InvitationResult result =
                invitations.inviteTenantUser(tenantId, request.email(), request.fullName(), request.role());
        User user = load(tenantId, result.userId());
        user.updateProfile(request.fullName(), request.phone());
        return withInvitation(user, result);
    }

    @Transactional(readOnly = true)
    public PageResponse<EmployeeResponse> list(UserRole role, UserStatus status, Pageable requested) {
        UUID tenantId = currentUserProvider.require().requireTenantId();
        if (role != null) {
            requireEmployeeRole(role);
        }
        Pageable pageable = Pageables.restrict(requested, SORTABLE, DEFAULT_SORT);
        return PageResponse.of(users.searchEmployees(tenantId, EMPLOYEE_ROLES, role, status, pageable),
                EmployeeResponse::from);
    }

    @Transactional(readOnly = true)
    public EmployeeResponse get(UUID id) {
        UUID tenantId = currentUserProvider.require().requireTenantId();
        return EmployeeResponse.from(load(tenantId, id));
    }

    @Transactional
    public EmployeeResponse update(UUID id, UpdateEmployeeRequest request) {
        CurrentUser caller = currentUserProvider.require();
        UUID tenantId = caller.requireTenantId();
        requireEmployeeRole(request.role());
        User user = load(tenantId, id);
        checkVersion(user, request.version());

        if (user.getRole() != request.role()) {
            if (user.getId().equals(caller.userId())) {
                throw new BusinessRuleViolationException("You cannot change your own role");
            }
            if (user.getRole() == UserRole.ADMIN && user.isActive()) {
                ensureAnotherActiveAdmin(tenantId, user);
            }
            user.changeRole(request.role());
        }
        user.updateProfile(request.fullName(), request.phone());
        return EmployeeResponse.from(users.saveAndFlush(user));
    }

    /** Blocks login and refresh immediately; already-issued access tokens expire within 15 minutes. */
    @Transactional
    public EmployeeResponse disable(UUID id, long version) {
        CurrentUser caller = currentUserProvider.require();
        UUID tenantId = caller.requireTenantId();
        User user = load(tenantId, id);
        checkVersion(user, version);

        if (user.getId().equals(caller.userId())) {
            throw new BusinessRuleViolationException("You cannot disable your own account");
        }
        if (!user.isActive()) {
            throw new BusinessRuleViolationException("Only ACTIVE users can be disabled");
        }
        if (user.getRole() == UserRole.ADMIN) {
            ensureAnotherActiveAdmin(tenantId, user);
        }
        user.disable();
        // Same transaction: if anything below fails, the user stays enabled and sessions stay as they were.
        events.publishEvent(new UserDeactivatedEvent(user.getId(), tenantId));
        return EmployeeResponse.from(users.saveAndFlush(user));
    }

    @Transactional
    public EmployeeResponse enable(UUID id, long version) {
        UUID tenantId = currentUserProvider.require().requireTenantId();
        User user = load(tenantId, id);
        checkVersion(user, version);
        if (user.getStatus() != UserStatus.DISABLED) {
            throw new BusinessRuleViolationException("Only DISABLED users can be enabled");
        }
        user.enable();
        return EmployeeResponse.from(users.saveAndFlush(user));
    }

    /** New setup link for someone who hasn't accepted yet (old links stop working). */
    @Transactional
    public EmployeeInvitationResponse resendInvitation(UUID id) {
        UUID tenantId = currentUserProvider.require().requireTenantId();
        User user = load(tenantId, id);
        if (!user.isInvited()) {
            throw new BusinessRuleViolationException("This user has already accepted their invitation");
        }
        return withInvitation(user, invitations.reissue(user));
    }

    // ---------- rules ----------

    /**
     * An organization must never end up with zero active ADMINs (nobody could manage it any more).
     * lockActiveAdmins takes row locks, so two concurrent "disable the other admin" requests can't both pass.
     */
    private void ensureAnotherActiveAdmin(UUID tenantId, User target) {
        List<User> activeAdmins = users.lockActiveAdmins(tenantId);
        boolean anotherExists = activeAdmins.stream().anyMatch(admin -> !admin.getId().equals(target.getId()));
        if (!anotherExists) {
            throw new BusinessRuleViolationException("An organization must keep at least one active ADMIN");
        }
    }

    private static void requireEmployeeRole(UserRole role) {
        if (!EMPLOYEE_ROLES.contains(role)) {
            throw new InvalidRequestException("Role must be one of ADMIN, MANAGER, TECHNICIAN");
        }
    }

    private static void checkVersion(User user, long expectedVersion) {
        if (!Objects.equals(user.getVersion(), expectedVersion)) {
            throw new ConflictException("This user was modified by someone else. Reload and try again.");
        }
    }

    /** Not found and "belongs to another organization" look identical (404), by design. */
    private User load(UUID tenantId, UUID id) {
        return users.findByIdAndTenantId(id, tenantId)
                .filter(user -> EMPLOYEE_ROLES.contains(user.getRole()))
                .orElseThrow(() -> new ResourceNotFoundException("User", id));
    }

    private static EmployeeInvitationResponse withInvitation(User user,
                                                            UserInvitationService.InvitationResult result) {
        return new EmployeeInvitationResponse(EmployeeResponse.from(user),
                new EmployeeInvitationResponse.Invitation(result.setupUrl(), result.expiresAt()));
    }
}
