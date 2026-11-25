package com.opspilot.inventory;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

interface InventoryItemRepository extends Repository<InventoryItem, UUID> {

    InventoryItem saveAndFlush(InventoryItem item);

    Optional<InventoryItem> findByIdAndTenantId(UUID id, UUID tenantId);

    List<InventoryItem> findByTenantIdAndIdIn(UUID tenantId, Collection<UUID> ids);

    @Query("""
            select count(i) > 0 from InventoryItem i
            where i.tenantId = :tenantId and lower(i.sku) = lower(:sku) and (:excludeId is null or i.id <> :excludeId)
            """)
    boolean skuTaken(@Param("tenantId") UUID tenantId, @Param("sku") String sku, @Param("excludeId") UUID excludeId);

    @Query("""
            select i from InventoryItem i
            where i.tenantId = :tenantId
              and (:status is null or i.status = :status)
              and (:pattern is null or lower(i.name) like :pattern escape '\\' or lower(i.sku) like :pattern escape '\\')
            """)
    Page<InventoryItem> search(@Param("tenantId") UUID tenantId, @Param("status") ItemStatus status,
                               @Param("pattern") String pattern, Pageable pageable);
}
