package com.opspilot.tenant;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.opspilot.common.exception.ConflictException;
import com.opspilot.common.exception.ResourceNotFoundException;
import com.opspilot.common.web.PageResponse;
import com.opspilot.common.web.Pageables;
import com.opspilot.tenant.dto.CreateTenantRequest;
import com.opspilot.tenant.dto.TenantOnboardingResponse;
import com.opspilot.tenant.dto.TenantResponse;
import com.opspilot.tenant.dto.UpdateTenantStatusRequest;
import com.opspilot.user.UserInvitationService;
import com.opspilot.user.UserRole;

/**
 * Platform-level tenant management (SUPER_ADMIN only; enforced by the /api/v1/platform/** URL rule).
 * Tenants are not tenant-owned data, so these queries are intentionally NOT filtered by tenant.
 */
@Service
public class TenantService {

    private static final Set<String> SORTABLE = Set.of("name", "code", "status", "createdAt");
    // newest first: with self-sign-up (D-073) the platform admin mostly wants to see who just joined
    private static final Sort DEFAULT_SORT = Sort.by(Sort.Direction.DESC, "createdAt");

    private final TenantRepository tenantRepository;
    private final UserInvitationService userInvitationService;

    public TenantService(TenantRepository tenantRepository, UserInvitationService userInvitationService) {
        this.tenantRepository = tenantRepository;
        this.userInvitationService = userInvitationService;
    }

    /**
     * Onboard an organization: tenant + INVITED first ADMIN + one-time setup link, in ONE transaction.
     * If anything fails (e.g. duplicate code), nothing is saved: no half-created organizations.
     */
    @Transactional
    public TenantOnboardingResponse create(CreateTenantRequest request) {
        Tenant tenant = Tenant.register(request.code(), request.name(), request.timeZone(),
                request.contactEmail(), request.contactPhone());
        // Friendly check first; the UNIQUE constraint still protects against two simultaneous requests
        if (tenantRepository.existsByCode(tenant.getCode())) {
            throw new ConflictException("Organization code '" + tenant.getCode() + "' is already taken");
        }
        tenant = tenantRepository.saveAndFlush(tenant);

        UserInvitationService.InvitationResult invitation = userInvitationService.inviteTenantUser(
                tenant.getId(), request.admin().email(), request.admin().fullName(), UserRole.ADMIN);

        return new TenantOnboardingResponse(TenantResponse.from(tenant),
                new TenantOnboardingResponse.AdminInvitation(invitation.userId(), invitation.email(),
                        invitation.setupUrl(), invitation.expiresAt()));
    }

    @Transactional(readOnly = true)
    public PageResponse<TenantResponse> list(TenantStatus statusOrNull, Pageable requested) {
        Pageable pageable = Pageables.restrict(requested, SORTABLE, DEFAULT_SORT);
        Page<Tenant> page = statusOrNull == null
                ? tenantRepository.findAll(pageable)
                : tenantRepository.findAllByStatus(statusOrNull, pageable);
        return PageResponse.of(page, TenantResponse::from);
    }

    @Transactional(readOnly = true)
    public TenantResponse get(UUID id) {
        return TenantResponse.from(load(id));
    }

    /**
     * Activate or suspend. Suspension takes effect immediately for login and refresh
     * (AuthService checks tenant status); existing access tokens expire within 15 minutes.
     */
    @Transactional
    public TenantResponse updateStatus(UUID id, UpdateTenantStatusRequest request) {
        Tenant tenant = load(id);
        if (!Objects.equals(tenant.getVersion(), request.version())) {
            throw new ConflictException("Organization was modified by someone else. Reload and try again.");
        }
        switch (request.status()) {
            case ACTIVE -> tenant.activate();
            case SUSPENDED -> tenant.suspend();
        }
        // saveAndFlush so the response carries the incremented version and new updatedAt
        return TenantResponse.from(tenantRepository.saveAndFlush(tenant));
    }

    private Tenant load(UUID id) {
        return tenantRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Organization", id));
    }
}
