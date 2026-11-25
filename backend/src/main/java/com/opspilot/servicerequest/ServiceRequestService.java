package com.opspilot.servicerequest;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.opspilot.asset.AssetDirectory;
import com.opspilot.asset.AssetRef;
import com.opspilot.common.exception.BusinessRuleViolationException;
import com.opspilot.common.exception.ConflictException;
import com.opspilot.common.exception.ResourceNotFoundException;
import com.opspilot.common.persistence.TenantCounters;
import com.opspilot.common.security.CurrentUser;
import com.opspilot.common.security.CurrentUserProvider;
import com.opspilot.common.web.LikePatterns;
import com.opspilot.common.web.PageResponse;
import com.opspilot.common.web.Pageables;
import com.opspilot.common.web.References;
import com.opspilot.customer.CustomerDirectory;
import com.opspilot.customer.CustomerRef;
import com.opspilot.servicerequest.dto.LogServiceRequest;
import com.opspilot.servicerequest.dto.PortalServiceRequestResponse;
import com.opspilot.servicerequest.dto.RaiseServiceRequest;
import com.opspilot.servicerequest.dto.ServiceRequestResponse;

/**
 * Service requests: customers raise them (portal) or staff log them (phone-in); ADMIN/MANAGER approve or reject.
 *
 * Tenant from the JWT; customer of a portal caller from the customer_users link; asset must belong to THAT customer.
 */
@Service
public class ServiceRequestService {

    static final String COUNTER = "service_request";
    private static final Set<String> SORTABLE = Set.of("createdAt", "priority", "status", "requestNumber",
            "preferredDate");
    private static final Sort DEFAULT_SORT = Sort.by(Sort.Direction.DESC, "createdAt");

    private final ApplicationEventPublisher events;
    private final ServiceRequestRepository requests;
    private final CustomerDirectory customers;
    private final AssetDirectory assets;
    private final TenantCounters counters;
    private final CurrentUserProvider currentUserProvider;
    private final Clock clock;

    public ServiceRequestService(ServiceRequestRepository requests, CustomerDirectory customers, AssetDirectory assets,
                                 TenantCounters counters, CurrentUserProvider currentUserProvider, Clock clock,
                                 ApplicationEventPublisher events) {
        this.requests = requests;
        this.customers = customers;
        this.assets = assets;
        this.counters = counters;
        this.currentUserProvider = currentUserProvider;
        this.clock = clock;
        this.events = events;
    }

    // ---------------- customer portal ----------------

    @Transactional
    public PortalServiceRequestResponse raise(RaiseServiceRequest body) {
        CurrentUser caller = currentUserProvider.require();
        UUID tenantId = caller.requireTenantId();
        UUID customerId = myCustomerId(tenantId, caller);
        AssetRef asset = checkedAsset(tenantId, customerId, body.assetId());
        ServiceRequest saved = submit(tenantId, customerId, body.assetId(), body.title(), body.description(),
                body.priority(), body.preferredDate(), caller.userId());
        return PortalServiceRequestResponse.from(saved, asset);
    }

    @Transactional(readOnly = true)
    public PageResponse<PortalServiceRequestResponse> myRequests(ServiceRequestStatus status, Pageable requested) {
        CurrentUser caller = currentUserProvider.require();
        UUID tenantId = caller.requireTenantId();
        UUID customerId = myCustomerId(tenantId, caller);
        Page<ServiceRequest> page = requests.search(tenantId, customerId, status, null, null, -1,
                Pageables.restrict(requested, SORTABLE, DEFAULT_SORT));
        Map<UUID, AssetRef> assetRefs = assetsOf(tenantId, page.getContent());
        return PageResponse.of(page, r -> PortalServiceRequestResponse.from(r, assetRefs.get(r.getAssetId())));
    }

    @Transactional(readOnly = true)
    public PortalServiceRequestResponse myRequest(UUID id) {
        CurrentUser caller = currentUserProvider.require();
        UUID tenantId = caller.requireTenantId();
        ServiceRequest request = loadOwn(tenantId, myCustomerId(tenantId, caller), id);
        return PortalServiceRequestResponse.from(request, assetOf(tenantId, request));
    }

    @Transactional
    public PortalServiceRequestResponse cancelMine(UUID id, long version) {
        CurrentUser caller = currentUserProvider.require();
        UUID tenantId = caller.requireTenantId();
        ServiceRequest request = loadOwn(tenantId, myCustomerId(tenantId, caller), id);
        checkVersion(request, version);
        request.cancel();
        return PortalServiceRequestResponse.from(requests.saveAndFlush(request), assetOf(tenantId, request));
    }

    // ---------------- staff ----------------

    @Transactional
    public ServiceRequestResponse log(LogServiceRequest body) {
        CurrentUser caller = currentUserProvider.require();
        UUID tenantId = caller.requireTenantId();
        CustomerRef customer = customers.require(tenantId, body.customerId());
        if (!customer.isActive()) {
            throw new BusinessRuleViolationException("Customer '" + customer.name() + "' is inactive");
        }
        AssetRef asset = checkedAsset(tenantId, customer.id(), body.assetId());
        ServiceRequest saved = submit(tenantId, customer.id(), body.assetId(), body.title(), body.description(),
                body.priority(), body.preferredDate(), caller.userId());
        return ServiceRequestResponse.from(saved, customer, asset);
    }

    @Transactional(readOnly = true)
    public PageResponse<ServiceRequestResponse> list(UUID customerId, ServiceRequestStatus status,
                                                     ServiceRequestPriority priority, String q, Pageable requested) {
        UUID tenantId = tenantId();
        Page<ServiceRequest> page = requests.search(tenantId, customerId, status, priority, LikePatterns.contains(q),
                References.number(q, "SR"), Pageables.restrict(requested, SORTABLE, DEFAULT_SORT));
        Map<UUID, CustomerRef> customerRefs = customers.findAll(tenantId,
                page.getContent().stream().map(ServiceRequest::getCustomerId).distinct().toList());
        Map<UUID, AssetRef> assetRefs = assetsOf(tenantId, page.getContent());
        return PageResponse.of(page, r -> ServiceRequestResponse.from(r, customerRefs.get(r.getCustomerId()),
                assetRefs.get(r.getAssetId())));
    }

    @Transactional(readOnly = true)
    public ServiceRequestResponse get(UUID id) {
        UUID tenantId = tenantId();
        return staffView(tenantId, load(tenantId, id));
    }

    @Transactional
    public ServiceRequestResponse approve(UUID id, long version, ServiceRequestPriority priority) {
        CurrentUser caller = currentUserProvider.require();
        UUID tenantId = caller.requireTenantId();
        ServiceRequest request = load(tenantId, id);
        checkVersion(request, version);
        request.approve(caller.userId(), clock.instant(), priority);
        ServiceRequest saved = requests.saveAndFlush(request);
        events.publishEvent(new ServiceRequestReviewedEvent(tenantId, saved.getId(), saved.reference(), saved.getTitle(),
                saved.getCustomerId(), true, null));
        return staffView(tenantId, saved);
    }

    @Transactional
    public ServiceRequestResponse reject(UUID id, long version, String reason) {
        CurrentUser caller = currentUserProvider.require();
        UUID tenantId = caller.requireTenantId();
        ServiceRequest request = load(tenantId, id);
        checkVersion(request, version);
        request.reject(caller.userId(), clock.instant(), reason);
        ServiceRequest saved = requests.saveAndFlush(request);
        events.publishEvent(new ServiceRequestReviewedEvent(tenantId, saved.getId(), saved.reference(), saved.getTitle(),
                saved.getCustomerId(), false, reason));
        return staffView(tenantId, saved);
    }

    @Transactional
    public ServiceRequestResponse cancel(UUID id, long version) {
        UUID tenantId = tenantId();
        ServiceRequest request = load(tenantId, id);
        checkVersion(request, version);
        request.cancel();
        return staffView(tenantId, requests.saveAndFlush(request));
    }

    // ---------------- helpers ----------------

    private ServiceRequest submit(UUID tenantId, UUID customerId, UUID assetId, String title, String description,
                                  ServiceRequestPriority priority, LocalDate preferredDate, UUID raisedBy) {
        long number = counters.next(tenantId, COUNTER);
        return requests.saveAndFlush(ServiceRequest.submit(tenantId, number, customerId, assetId, title, description,
                priority, preferredDate, raisedBy));
    }

    /**
     * The asset (optional) must belong to the request's customer and be ACTIVE. An asset of another customer gives the
     * same 404 as a missing one, so a customer can't probe other customers' asset ids.
     */
    private AssetRef checkedAsset(UUID tenantId, UUID customerId, UUID assetId) {
        if (assetId == null) {
            return null;
        }
        AssetRef asset = assets.require(tenantId, assetId);
        if (!asset.customerId().equals(customerId)) {
            throw new ResourceNotFoundException("Asset", assetId);
        }
        if (!asset.isActive()) {
            throw new BusinessRuleViolationException("Asset '" + asset.name() + "' is retired");
        }
        return asset;
    }

    private UUID myCustomerId(UUID tenantId, CurrentUser caller) {
        return customers.customerIdOfLogin(tenantId, caller.userId())
                .orElseThrow(() -> new ResourceNotFoundException("Customer", caller.userId()));
    }

    private ServiceRequestResponse staffView(UUID tenantId, ServiceRequest request) {
        return ServiceRequestResponse.from(request, customers.require(tenantId, request.getCustomerId()),
                assetOf(tenantId, request));
    }

    private AssetRef assetOf(UUID tenantId, ServiceRequest request) {
        return request.getAssetId() == null ? null : assets.require(tenantId, request.getAssetId());
    }

    private Map<UUID, AssetRef> assetsOf(UUID tenantId, List<ServiceRequest> page) {
        return assets.findAll(tenantId, page.stream().map(ServiceRequest::getAssetId).filter(Objects::nonNull)
                .distinct().toList());
    }

    private UUID tenantId() {
        return currentUserProvider.require().requireTenantId();
    }

    private ServiceRequest load(UUID tenantId, UUID id) {
        return requests.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Service request", id));
    }

    private ServiceRequest loadOwn(UUID tenantId, UUID customerId, UUID id) {
        return requests.findByIdAndTenantIdAndCustomerId(id, tenantId, customerId)
                .orElseThrow(() -> new ResourceNotFoundException("Service request", id));
    }

    private static void checkVersion(ServiceRequest request, long expected) {
        if (!Objects.equals(request.getVersion(), expected)) {
            throw new ConflictException("This request was modified by someone else. Reload and try again.");
        }
    }
}
