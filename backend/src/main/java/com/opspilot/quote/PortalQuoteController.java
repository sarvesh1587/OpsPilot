package com.opspilot.quote;

import java.util.UUID;

import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.opspilot.common.web.PageResponse;
import com.opspilot.quote.QuoteDtos.Decline;
import com.opspilot.quote.QuoteDtos.QuoteSummary;
import com.opspilot.quote.QuoteDtos.QuoteView;

/** The customer's quotes in the portal: read, approve, decline. The customer comes from the login, never the URL. */
@RestController
@RequestMapping("/api/v1/portal/quotes")
@PreAuthorize("hasRole('CUSTOMER')")
public class PortalQuoteController {

    private final QuoteService service;

    public PortalQuoteController(QuoteService service) {
        this.service = service;
    }

    @GetMapping
    public PageResponse<QuoteSummary> list(@RequestParam(defaultValue = "0") int page,
                                           @RequestParam(defaultValue = "20") int size) {
        return service.listMine(page, size);
    }

    @GetMapping("/{id}")
    public QuoteView get(@PathVariable UUID id) {
        return service.getMine(id);
    }

    @PostMapping("/{id}/approve")
    public QuoteView approve(@PathVariable UUID id) {
        return service.approve(id);
    }

    @PostMapping("/{id}/decline")
    public QuoteView decline(@PathVariable UUID id, @Valid @RequestBody Decline body) {
        return service.decline(id, body.reason());
    }
}
