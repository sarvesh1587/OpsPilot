package com.opspilot.asset;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.springframework.data.domain.Page;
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
import com.opspilot.common.web.LikePatterns;
import com.opspilot.common.web.PageResponse;
import com.opspilot.common.web.Pageables;
import com.opspilot.asset.dto.AssetRequest;
import com.opspilot.asset.dto.AssetResponse;
import com.opspilot.asset.dto.PortalAssetResponse;
import com.opspilot.asset.dto.UpdateAssetRequest;
import com.opspilot.customer.CustomerDirectory;
import com.opspilot.customer.CustomerRef;

/**
 * Equipment at customers. tenantId always from the JWT; the customer is checked through the customer module's
 * public CustomerDirectory (never its repositories), and the composite FK fk_assets_customer is the DB safety net.
 */
@Service
public class AssetService {

    private static final Set<String> SORTABLE = Set.of("name", "category", "status", "installedOn",
            "warrantyExpiresOn", "createdAt");
    private static final Sort DEFAULT_SORT = Sort.by("name");

    private final AssetRepository assets;
    private final CustomerDirectory customers;
    private final CurrentUserProvider currentUserProvider;

    public AssetService(AssetRepository assets, CustomerDirectory customers, CurrentUserProvider currentUserProvider) {
        this.assets = assets;
        this.customers = customers;
        this.currentUserProvider = currentUserProvider;
    }

    @Transactional
    public AssetResponse create(AssetRequest request) {
        UUID tenantId = tenantId();
        CustomerRef customer = requireActiveCustomer(tenantId, request.customerId());
        checkDates(request.toDetails());
        checkSerialFree(tenantId, request.serialNumber(), null);
        Asset asset = assets.saveAndFlush(Asset.create(tenantId, request.toDetails()));
        return AssetResponse.from(asset, customer);
    }

    @Transactional(readOnly = true)
    public PageResponse<AssetResponse> list(UUID customerId, AssetStatus status, String category, String q,
                                            Pageable requested) {
        UUID tenantId = tenantId();
        Pageable pageable = Pageables.restrict(requested, SORTABLE, DEFAULT_SORT);
        String categoryFilter = category == null || category.isBlank() ? null : category.trim().toLowerCase(Locale.ROOT);
        Page<Asset> page = assets.search(tenantId, customerId, status, categoryFilter, LikePatterns.contains(q),
                pageable);
        Map<UUID, CustomerRef> names = customers.findAll(tenantId,
                page.getContent().stream().map(Asset::getCustomerId).distinct().toList());
        return PageResponse.of(page, asset -> AssetResponse.from(asset, names.get(asset.getCustomerId())));
    }

    @Transactional(readOnly = true)
    public AssetResponse get(UUID id) {
        UUID tenantId = tenantId();
        Asset asset = load(tenantId, id);
        return AssetResponse.from(asset, customers.require(tenantId, asset.getCustomerId()));
    }

    @Transactional
    public AssetResponse update(UUID id, UpdateAssetRequest request) {
        UUID tenantId = tenantId();
        Asset asset = load(tenantId, id);
        checkVersion(asset, request.version());
        CustomerRef customer = asset.getCustomerId().equals(request.customerId())
                ? customers.require(tenantId, request.customerId())
                : requireActiveCustomer(tenantId, request.customerId()); // moving to another customer
        checkDates(request.toDetails());
        checkSerialFree(tenantId, request.serialNumber(), asset.getId());
        asset.update(request.toDetails());
        return AssetResponse.from(assets.saveAndFlush(asset), customer);
    }

    @Transactional
    public AssetResponse retire(UUID id, long version) {
        UUID tenantId = tenantId();
        Asset asset = load(tenantId, id);
        checkVersion(asset, version);
        if (!asset.isActive()) {
            throw new BusinessRuleViolationException("Asset is already retired");
        }
        asset.retire();
        return AssetResponse.from(assets.saveAndFlush(asset), customers.require(tenantId, asset.getCustomerId()));
    }

    @Transactional
    public AssetResponse reactivate(UUID id, long version) {
        UUID tenantId = tenantId();
        Asset asset = load(tenantId, id);
        checkVersion(asset, version);
        if (asset.isActive()) {
            throw new BusinessRuleViolationException("Asset is already active");
        }
        CustomerRef customer = requireActiveCustomer(tenantId, asset.getCustomerId());
        asset.reactivate();
        return AssetResponse.from(assets.saveAndFlush(asset), customer);
    }

    // ---------------- customer portal ----------------

    @Transactional(readOnly = true)
    public List<PortalAssetResponse> myAssets() {
        Caller caller = portalCaller();
        return assets.findByTenantIdAndCustomerIdOrderByNameAsc(caller.tenantId(), caller.customerId()).stream()
                .map(PortalAssetResponse::from)
                .toList();
    }

    /** 404 unless the asset belongs to the caller's OWN customer (not just their organization). */
    @Transactional(readOnly = true)
    public PortalAssetResponse myAsset(UUID id) {
        Caller caller = portalCaller();
        return assets.findByIdAndTenantIdAndCustomerId(id, caller.tenantId(), caller.customerId())
                .map(PortalAssetResponse::from)
                .orElseThrow(() -> new ResourceNotFoundException("Asset", id));
    }

    // ---------------- helpers ----------------

    private record Caller(UUID tenantId, UUID customerId) {
    }

    private Caller portalCaller() {
        CurrentUser user = currentUserProvider.require();
        UUID tenantId = user.requireTenantId();
        UUID customerId = customers.customerIdOfLogin(tenantId, user.userId())
                .orElseThrow(() -> new ResourceNotFoundException("Customer", user.userId()));
        return new Caller(tenantId, customerId);
    }

    private UUID tenantId() {
        return currentUserProvider.require().requireTenantId();
    }

    private Asset load(UUID tenantId, UUID id) {
        return assets.findByIdAndTenantId(id, tenantId).orElseThrow(() -> new ResourceNotFoundException("Asset", id));
    }

    private CustomerRef requireActiveCustomer(UUID tenantId, UUID customerId) {
        CustomerRef customer = customers.require(tenantId, customerId);
        if (!customer.isActive()) {
            throw new BusinessRuleViolationException("Customer '" + customer.name() + "' is inactive");
        }
        return customer;
    }

    private static void checkDates(Asset.Details details) {
        if (details.installedOn() != null && details.warrantyExpiresOn() != null
                && details.warrantyExpiresOn().isBefore(details.installedOn())) {
            throw new InvalidRequestException("warrantyExpiresOn cannot be before installedOn");
        }
    }

    private void checkSerialFree(UUID tenantId, String serialNumber, UUID excludeId) {
        if (serialNumber != null && !serialNumber.isBlank()
                && assets.serialNumberTaken(tenantId, serialNumber.trim(), excludeId)) {
            throw new ConflictException("An asset with serial number '" + serialNumber.trim()
                    + "' already exists in this organization");
        }
    }

    private static void checkVersion(Asset asset, long expected) {
        if (!Objects.equals(asset.getVersion(), expected)) {
            throw new ConflictException("This asset was modified by someone else. Reload and try again.");
        }
    }
}
