package com.opspilot.inventory;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

interface StockMovementRepository extends Repository<StockMovement, UUID> {

    @Query("""
            select m from StockMovement m
            where m.tenantId = :tenantId
              and (:itemId is null or m.itemId = :itemId)
              and (:warehouseId is null or m.warehouseId = :warehouseId)
              and (:workOrderId is null or m.workOrderId = :workOrderId)
              and (:type is null or m.type = :type)
            """)
    Page<StockMovement> search(@Param("tenantId") UUID tenantId, @Param("itemId") UUID itemId,
                               @Param("warehouseId") UUID warehouseId, @Param("workOrderId") UUID workOrderId,
                               @Param("type") MovementType type, Pageable pageable);

    /** Net quantity used on a job per item: issued (negative changes) minus returned, as a positive number. */
    @Query("""
            select new com.opspilot.inventory.StockMovementRepository$NetUse(m.itemId, sum(-m.quantityChange))
            from StockMovement m
            where m.tenantId = :tenantId and m.workOrderId = :workOrderId
            group by m.itemId
            """)
    List<NetUse> netUseByItem(@Param("tenantId") UUID tenantId, @Param("workOrderId") UUID workOrderId);

    record NetUse(UUID itemId, BigDecimal quantity) {
    }
}
