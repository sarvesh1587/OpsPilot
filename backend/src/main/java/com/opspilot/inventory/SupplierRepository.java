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

interface SupplierRepository extends Repository<Supplier, UUID> {

    Supplier saveAndFlush(Supplier supplier);

    Optional<Supplier> findByIdAndTenantId(UUID id, UUID tenantId);

    List<Supplier> findByTenantIdAndIdIn(UUID tenantId, Collection<UUID> ids);

    @Query("""
            select count(s) > 0 from Supplier s
            where s.tenantId = :tenantId and lower(s.name) = lower(:name) and (:excludeId is null or s.id <> :excludeId)
            """)
    boolean nameTaken(@Param("tenantId") UUID tenantId, @Param("name") String name, @Param("excludeId") UUID excludeId);

    @Query("""
            select s from Supplier s
            where s.tenantId = :tenantId
              and (:status is null or s.status = :status)
              and (:pattern is null or lower(s.name) like :pattern escape '\\'
                   or lower(coalesce(s.contactName, '')) like :pattern escape '\\')
            """)
    Page<Supplier> search(@Param("tenantId") UUID tenantId, @Param("status") SupplierStatus status,
                          @Param("pattern") String pattern, Pageable pageable);
}
