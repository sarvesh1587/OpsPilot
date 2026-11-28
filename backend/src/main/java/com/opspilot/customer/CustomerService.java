package com.opspilot.customer;

import java.time.Clock;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.opspilot.common.exception.BusinessRuleViolationException;
import com.opspilot.common.exception.ConflictException;
import com.opspilot.common.exception.ResourceNotFoundException;
import com.opspilot.common.security.CurrentUser;
import com.opspilot.common.security.CurrentUserProvider;
import com.opspilot.common.web.PageResponse;
import com.opspilot.common.web.LikePatterns;
import com.opspilot.common.web.Pageables;
import com.opspilot.customer.dto.CustomerLoginInvitationResponse;
import com.opspilot.customer.dto.CustomerRequest;
import com.opspilot.customer.dto.CustomerResponse;
import com.opspilot.customer.dto.InviteCustomerLoginRequest;
import com.opspilot.customer.dto.PortalCustomerResponse;
import com.opspilot.customer.dto.UpdateCustomerRequest;
import com.opspilot.user.CustomerLoginService;
import com.opspilot.user.LoginAccount;
import com.opspilot.user.UserInvitationService.InvitationResult;

/**
 * Customers of an organization and the people who log in for them.
 *
 * TENANT RULE: tenantId always comes from the caller's JWT. CUSTOMER RULE: a login is reached only through its
 * customer ("/customers/{id}/logins/{userId}"), and the link row must match BOTH, so a login of customer B can't be
 * changed through customer A's URL.
 */
@Service
public class CustomerService {

    private static final Set<String> SORTABLE = Set.of("name", "type", "status", "createdAt");
    private static final Sort DEFAULT_SORT = Sort.by("name");

    private final CustomerRepository customers;
    private final CustomerUserRepository links;
    private final CustomerLoginService logins;
    private final CurrentUserProvider currentUserProvider;
    private final Clock clock;

    public CustomerService(CustomerRepository customers, CustomerUserRepository links, CustomerLoginService logins,
                           CurrentUserProvider currentUserProvider, Clock clock) {
        this.customers = customers;
        this.links = links;
        this.logins = logins;
        this.currentUserProvider = currentUserProvider;
        this.clock = clock;
    }

    // ---------------- customers ----------------

    @Transactional
    public CustomerResponse create(CustomerRequest request) {
        UUID tenantId = tenantId();
        return CustomerResponse.from(customers.saveAndFlush(Customer.create(tenantId, request.toDetails())));
    }

    @Transactional(readOnly = true)
    public PageResponse<CustomerResponse> list(String q, CustomerType type, CustomerStatus status,
                                               Pageable requested) {
        Pageable pageable = Pageables.restrict(requested, SORTABLE, DEFAULT_SORT);
        return PageResponse.of(customers.search(tenantId(), type, status, LikePatterns.contains(q), pageable),
                CustomerResponse::from);
    }

    @Transactional(readOnly = true)
    public CustomerResponse get(UUID id) {
        return CustomerResponse.from(load(tenantId(), id));
    }

    @Transactional
    public CustomerResponse update(UUID id, UpdateCustomerRequest request) {
        Customer customer = load(tenantId(), id);
        checkVersion(customer.getVersion(), request.version());
        customer.update(request.toDetails());
        return CustomerResponse.from(customers.saveAndFlush(customer));
    }

    /** Site pin from the office map (D-081). Both numbers or neither; the customer's version protects other edits. */
    @Transactional
    public CustomerResponse setLocation(UUID id, java.math.BigDecimal latitude, java.math.BigDecimal longitude, long version) {
        if ((latitude == null) != (longitude == null)) {
            throw new com.opspilot.common.exception.InvalidRequestException("Give both latitude and longitude, or neither to remove the pin");
        }
        Customer customer = load(tenantId(), id);
        checkVersion(customer.getVersion(), version);
        customer.moveTo(latitude, longitude);
        return CustomerResponse.from(customers.saveAndFlush(customer));
    }

    /** Customer stays in the database; all of its logins are locked out in the same transaction (D-028). */
    @Transactional
    public CustomerResponse deactivate(UUID id, long version) {
        UUID tenantId = tenantId();
        Customer customer = load(tenantId, id);
        checkVersion(customer.getVersion(), version);
        if (!customer.isActive()) {
            throw new BusinessRuleViolationException("Customer is already inactive");
        }
        customer.deactivate();
        logins.lockOut(tenantId, loginIds(tenantId, id));
        return CustomerResponse.from(customers.saveAndFlush(customer));
    }

    /** Logins are NOT re-enabled automatically: staff enable each one they still trust. */
    @Transactional
    public CustomerResponse activate(UUID id, long version) {
        Customer customer = load(tenantId(), id);
        checkVersion(customer.getVersion(), version);
        if (customer.isActive()) {
            throw new BusinessRuleViolationException("Customer is already active");
        }
        customer.activate();
        return CustomerResponse.from(customers.saveAndFlush(customer));
    }

    // ---------------- customer logins ----------------

    @Transactional
    public CustomerLoginInvitationResponse inviteLogin(UUID customerId, InviteCustomerLoginRequest request) {
        UUID tenantId = tenantId();
        requireActive(load(tenantId, customerId));
        InvitationResult result = logins.invite(tenantId, request.email(), request.fullName(), request.phone());
        UUID createdBy = currentUserProvider.require().userId();
        links.save(new CustomerUser(result.userId(), tenantId, customerId, clock.instant(), createdBy));
        return withInvitation(logins.get(tenantId, result.userId()), result);
    }

    @Transactional(readOnly = true)
    public List<LoginAccount> listLogins(UUID customerId) {
        UUID tenantId = tenantId();
        load(tenantId, customerId); // 404 for another organization's customer
        return logins.find(tenantId, loginIds(tenantId, customerId));
    }

    @Transactional
    public LoginAccount disableLogin(UUID customerId, UUID userId, long version) {
        UUID tenantId = tenantId();
        requireLinked(tenantId, customerId, userId);
        return logins.disable(tenantId, userId, version);
    }

    @Transactional
    public LoginAccount enableLogin(UUID customerId, UUID userId, long version) {
        UUID tenantId = tenantId();
        requireLinked(tenantId, customerId, userId);
        requireActive(load(tenantId, customerId));
        return logins.enable(tenantId, userId, version);
    }

    @Transactional
    public CustomerLoginInvitationResponse resendLoginInvitation(UUID customerId, UUID userId) {
        UUID tenantId = tenantId();
        requireLinked(tenantId, customerId, userId);
        requireActive(load(tenantId, customerId));
        InvitationResult result = logins.resendInvitation(tenantId, userId);
        return withInvitation(logins.get(tenantId, userId), result);
    }

    // ---------------- customer portal ----------------

    /** The caller is a CUSTOMER login: find THEIR customer from the link table (never from a request parameter). */
    @Transactional(readOnly = true)
    public PortalCustomerResponse myCustomer() {
        CurrentUser caller = currentUserProvider.require();
        UUID tenantId = caller.requireTenantId();
        CustomerUser link = links.findByUserIdAndTenantId(caller.userId(), tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Customer", caller.userId()));
        return PortalCustomerResponse.from(load(tenantId, link.getCustomerId()));
    }

    // ---------------- helpers ----------------

    private UUID tenantId() {
        return currentUserProvider.require().requireTenantId();
    }

    private Customer load(UUID tenantId, UUID id) {
        return customers.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Customer", id));
    }

    private List<UUID> loginIds(UUID tenantId, UUID customerId) {
        return links.findByTenantIdAndCustomerId(tenantId, customerId).stream().map(CustomerUser::getUserId).toList();
    }

    /** Same 404 whether the login doesn't exist, belongs to another customer, or to another organization. */
    private void requireLinked(UUID tenantId, UUID customerId, UUID userId) {
        links.findByUserIdAndTenantId(userId, tenantId)
                .filter(link -> link.getCustomerId().equals(customerId))
                .orElseThrow(() -> new ResourceNotFoundException("Customer login", userId));
    }

    private static void requireActive(Customer customer) {
        if (!customer.isActive()) {
            throw new BusinessRuleViolationException("Customer is inactive. Activate the customer first.");
        }
    }

    private static void checkVersion(Long actual, long expected) {
        if (!Objects.equals(actual, expected)) {
            throw new ConflictException("This customer was modified by someone else. Reload and try again.");
        }
    }

    private static CustomerLoginInvitationResponse withInvitation(LoginAccount login, InvitationResult result) {
        return new CustomerLoginInvitationResponse(login,
                new CustomerLoginInvitationResponse.Invitation(result.setupUrl(), result.expiresAt()));
    }
}
