package com.opspilot.asset;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Tenant-scoped by design (D-023): bare Repository, every read takes a tenantId. */
interface AssetRepository extends Repository<Asset, UUID> {

    Asset saveAndFlush(Asset asset);

    Optional<Asset> findByIdAndTenantId(UUID id, UUID tenantId);

    List<Asset> findByTenantIdAndIdIn(UUID tenantId, Collection<UUID> ids);

    /** Portal: the asset must ALSO belong to the caller's customer. */
    Optional<Asset> findByIdAndTenantIdAndCustomerId(UUID id, UUID tenantId, UUID customerId);

    List<Asset> findByTenantIdAndCustomerIdOrderByNameAsc(UUID tenantId, UUID customerId);

    /** Friendly duplicate check before the unique index (uq_assets_tenant_serial) would reject the insert. */
    @Query("""
            select count(a) > 0 from Asset a
            where a.tenantId = :tenantId
              and lower(a.serialNumber) = lower(:serialNumber)
              and (:excludeId is null or a.id <> :excludeId)
            """)
    boolean serialNumberTaken(@Param("tenantId") UUID tenantId,
                              @Param("serialNumber") String serialNumber,
                              @Param("excludeId") UUID excludeId);

    /**
     * category is already lower-cased by the caller: "lower(:param)" on a NULL parameter fails in PostgreSQL (type unknown).
     * q matches name, model or serial number (already lower-cased, escaped and wrapped in %, or null). */
    @Query("""
            select a from Asset a
            where a.tenantId = :tenantId
              and (:customerId is null or a.customerId = :customerId)
              and (:status is null or a.status = :status)
              and (:category is null or lower(a.category) = :category)
              and (:pattern is null
                   or lower(a.name) like :pattern escape '\\'
                   or lower(a.model) like :pattern escape '\\'
                   or lower(a.serialNumber) like :pattern escape '\\')
            """)
    Page<Asset> search(@Param("tenantId") UUID tenantId,
                       @Param("customerId") UUID customerId,
                       @Param("status") AssetStatus status,
                       @Param("category") String category,
                       @Param("pattern") String pattern,
                       Pageable pageable);
}
