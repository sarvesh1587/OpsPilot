package com.opspilot.inventory;

import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

interface PurchaseOrderRepository extends Repository<PurchaseOrder, UUID> {

    PurchaseOrder saveAndFlush(PurchaseOrder po);

    Optional<PurchaseOrder> findByIdAndTenantId(UUID id, UUID tenantId);

    /** Row lock for receiving: two people booking the same delivery at once can't both pass the "remaining" check. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from PurchaseOrder p where p.id = :id and p.tenantId = :tenantId")
    Optional<PurchaseOrder> lockByIdAndTenantId(@Param("id") UUID id, @Param("tenantId") UUID tenantId);

    @Query("""
            select p from PurchaseOrder p
            where p.tenantId = :tenantId
              and (:status is null or p.status = :status)
              and (:supplierId is null or p.supplierId = :supplierId)
              and (:number is null or p.number = :number)
            """)
    Page<PurchaseOrder> search(@Param("tenantId") UUID tenantId, @Param("status") PurchaseOrderStatus status,
                               @Param("supplierId") UUID supplierId, @Param("number") Long number, Pageable pageable);
}
