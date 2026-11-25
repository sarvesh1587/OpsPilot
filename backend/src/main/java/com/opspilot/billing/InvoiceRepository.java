package com.opspilot.billing;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

interface InvoiceRepository extends Repository<Invoice, UUID> {

    Invoice saveAndFlush(Invoice invoice);

    Optional<Invoice> findByIdAndTenantId(UUID id, UUID tenantId);

    /** Payments: one at a time per invoice, so two can't both fit into the same balance. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from Invoice i where i.id = :id and i.tenantId = :tenantId")
    Optional<Invoice> findForUpdate(@Param("id") UUID id, @Param("tenantId") UUID tenantId);

    @Query("""
            select i from Invoice i
            where i.tenantId = :tenantId and i.workOrderId = :workOrderId and i.status <> com.opspilot.billing.InvoiceStatus.VOID
            """)
    Optional<Invoice> findLiveForWorkOrder(@Param("tenantId") UUID tenantId, @Param("workOrderId") UUID workOrderId);

    @Query("""
            select i from Invoice i
            where i.tenantId = :tenantId
              and (:customerId is null or i.customerId = :customerId)
              and (:status is null or i.status = :status)
              and (:number is null or i.number = :number)
              and (:overdueOnly = false or (i.status in (com.opspilot.billing.InvoiceStatus.ISSUED,
                                                       com.opspilot.billing.InvoiceStatus.PARTIALLY_PAID)
                                          and i.dueDate < :today))
            """)
    Page<Invoice> search(@Param("tenantId") UUID tenantId, @Param("customerId") UUID customerId,
                         @Param("status") InvoiceStatus status, @Param("number") Long number,
                         @Param("overdueOnly") boolean overdueOnly, @Param("today") LocalDate today,
                         Pageable pageable);

    /** Customer portal: never drafts. */
    @Query("""
            select i from Invoice i
            where i.tenantId = :tenantId and i.customerId = :customerId
              and i.status <> com.opspilot.billing.InvoiceStatus.DRAFT
              and (:status is null or i.status = :status)
            """)
    Page<Invoice> forCustomer(@Param("tenantId") UUID tenantId, @Param("customerId") UUID customerId,
                              @Param("status") InvoiceStatus status, Pageable pageable);

    @Query("""
            select i from Invoice i
            where i.id = :id and i.tenantId = :tenantId and i.customerId = :customerId
              and i.status <> com.opspilot.billing.InvoiceStatus.DRAFT
            """)
    Optional<Invoice> findForCustomer(@Param("id") UUID id, @Param("tenantId") UUID tenantId,
                                      @Param("customerId") UUID customerId);
}
