package com.opspilot.billing;

import java.net.URI;
import java.util.UUID;

import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.opspilot.billing.dto.InvoiceRequests;
import com.opspilot.billing.dto.InvoiceViews;
import com.opspilot.common.web.PageResponse;

/** Staff billing: ADMIN and MANAGER (D-039). Contract: API_DOCUMENTATION.md section 13. */
@RestController
@RequestMapping("/api/v1/invoices")
@PreAuthorize("hasRole('MANAGER')")
public class InvoiceController {

    private final InvoiceService service;

    public InvoiceController(InvoiceService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<InvoiceViews.Detail> create(@Valid @RequestBody InvoiceRequests.Create body) {
        return created(service.create(body));
    }

    @PostMapping("/from-work-order")
    public ResponseEntity<InvoiceViews.Detail> fromWorkOrder(@Valid @RequestBody InvoiceRequests.FromWorkOrder body) {
        return created(service.fromWorkOrder(body));
    }

    @GetMapping
    public PageResponse<InvoiceViews.Summary> list(@RequestParam(required = false) UUID customerId,
                                                   @RequestParam(required = false) InvoiceStatus status,
                                                   @RequestParam(required = false) String q,
                                                   @RequestParam(defaultValue = "false") boolean overdue,
                                                   @PageableDefault(size = 20) Pageable pageable) {
        return service.list(customerId, status, q, overdue, pageable);
    }

    @GetMapping("/{id}")
    public InvoiceViews.Detail get(@PathVariable UUID id) {
        return service.get(id);
    }

    @PutMapping("/{id}")
    public InvoiceViews.Detail update(@PathVariable UUID id, @Valid @RequestBody InvoiceRequests.UpdateDraft body) {
        return service.updateDraft(id, body);
    }

    @PostMapping("/{id}/issue")
    public InvoiceViews.Detail issue(@PathVariable UUID id, @Valid @RequestBody InvoiceRequests.Issue body) {
        return service.issue(id, body);
    }

    @PostMapping("/{id}/void")
    public InvoiceViews.Detail voidInvoice(@PathVariable UUID id, @Valid @RequestBody InvoiceRequests.VoidInvoice body) {
        return service.voidInvoice(id, body);
    }

    @PostMapping("/{id}/payments")
    public ResponseEntity<InvoiceViews.Detail> pay(@PathVariable UUID id, @Valid @RequestBody InvoiceRequests.Payment body) {
        return ResponseEntity.status(201).body(service.recordPayment(id, body));
    }

    private static ResponseEntity<InvoiceViews.Detail> created(InvoiceViews.Detail d) {
        return ResponseEntity.created(URI.create("/api/v1/invoices/" + d.id())).body(d);
    }
}
