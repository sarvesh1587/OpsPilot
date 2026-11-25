package com.opspilot.inventory;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

interface WarehouseRepository extends Repository<Warehouse, UUID> {

    Warehouse saveAndFlush(Warehouse warehouse);

    Optional<Warehouse> findByIdAndTenantId(UUID id, UUID tenantId);

    List<Warehouse> findByTenantIdOrderByNameAsc(UUID tenantId);

    List<Warehouse> findByTenantIdAndIdIn(UUID tenantId, Collection<UUID> ids);

    @Query("""
            select count(w) > 0 from Warehouse w
            where w.tenantId = :tenantId and lower(w.code) = lower(:code) and (:excludeId is null or w.id <> :excludeId)
            """)
    boolean codeTaken(@Param("tenantId") UUID tenantId, @Param("code") String code, @Param("excludeId") UUID excludeId);
}
