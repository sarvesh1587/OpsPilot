package com.opspilot.billing;

import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.opspilot.billing.dto.InvoiceViews;
import com.opspilot.common.web.PageResponse;

/** CUSTOMER logins: own invoices and what is still due. Read-only (online payment is not built, D-039). */
@RestController
@RequestMapping("/api/v1/portal/invoices")
@PreAuthorize("hasRole('CUSTOMER')")
public class PortalInvoiceController {

    private final PortalInvoiceService service;

    public PortalInvoiceController(PortalInvoiceService service) {
        this.service = service;
    }

    @GetMapping
    public PageResponse<InvoiceViews.PortalSummary> list(@RequestParam(required = false) InvoiceStatus status,
                                                         @PageableDefault(size = 20) Pageable pageable) {
        return service.list(status, pageable);
    }

    @GetMapping("/{id}")
    public InvoiceViews.PortalDetail get(@PathVariable UUID id) {
        return service.get(id);
    }
}
