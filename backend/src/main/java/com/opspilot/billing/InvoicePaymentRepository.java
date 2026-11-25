package com.opspilot.billing;

import java.util.List;
import java.util.UUID;

import org.springframework.data.repository.Repository;

interface InvoicePaymentRepository extends Repository<InvoicePayment, UUID> {

    InvoicePayment save(InvoicePayment payment);

    List<InvoicePayment> findByTenantIdAndInvoiceIdOrderByRecordedAtAsc(UUID tenantId, UUID invoiceId);
}
