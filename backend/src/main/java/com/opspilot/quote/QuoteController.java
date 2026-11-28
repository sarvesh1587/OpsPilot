package com.opspilot.quote;

import java.util.UUID;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import com.opspilot.common.web.PageResponse;
import com.opspilot.quote.QuoteDtos.CreateJob;
import com.opspilot.quote.QuoteDtos.QuoteSummary;
import com.opspilot.quote.QuoteDtos.QuoteView;
import com.opspilot.quote.QuoteDtos.SaveQuote;
import com.opspilot.quote.QuoteDtos.VersionBody;

/** Office side of quotes (ADMIN, MANAGER). */
@RestController
@RequestMapping("/api/v1/quotes")
@PreAuthorize("hasRole('MANAGER')")
public class QuoteController {

    private final QuoteService service;

    public QuoteController(QuoteService service) {
        this.service = service;
    }

    @GetMapping
    public PageResponse<QuoteSummary> list(@RequestParam(required = false) String status,
                                           @RequestParam(required = false) UUID customerId,
                                           @RequestParam(required = false) String q,
                                           @RequestParam(defaultValue = "0") int page,
                                           @RequestParam(defaultValue = "20") int size) {
        return service.list(status, customerId, q, page, size);
    }

    @GetMapping("/{id}")
    public QuoteView get(@PathVariable UUID id) {
        return service.get(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public QuoteView create(@Valid @RequestBody SaveQuote body) {
        return service.create(body);
    }

    @PutMapping("/{id}")
    public QuoteView update(@PathVariable UUID id, @Valid @RequestBody SaveQuote body) {
        return service.update(id, body);
    }

    @PostMapping("/{id}/send")
    public QuoteView send(@PathVariable UUID id, @Valid @RequestBody VersionBody body) {
        return service.send(id, body.version());
    }

    @PostMapping("/{id}/cancel")
    public QuoteView cancel(@PathVariable UUID id, @Valid @RequestBody VersionBody body) {
        return service.cancel(id, body.version());
    }

    @PostMapping("/{id}/work-order")
    public QuoteView createJob(@PathVariable UUID id, @Valid @RequestBody CreateJob body) {
        return service.createJob(id, body.version(), body.technicianIds());
    }
}
