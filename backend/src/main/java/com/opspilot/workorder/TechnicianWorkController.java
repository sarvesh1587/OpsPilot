package com.opspilot.workorder;

import java.util.UUID;

import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.opspilot.common.web.PageResponse;
import com.opspilot.workorder.dto.CompleteRequest;
import com.opspilot.workorder.dto.ReasonRequest;
import com.opspilot.workorder.dto.Views.TechnicianJob;
import com.opspilot.workorder.dto.Views.TechnicianJobSummary;

/** TECHNICIAN only (managers use /work-orders). "My" = the caller from the token. */
@RestController
@RequestMapping("/api/v1/technician/work-orders")
@PreAuthorize("hasRole('TECHNICIAN')")
public class TechnicianWorkController {

    private final TechnicianWorkService service;

    public TechnicianWorkController(TechnicianWorkService service) {
        this.service = service;
    }

    @GetMapping
    public PageResponse<TechnicianJobSummary> myJobs(@RequestParam(required = false) WorkOrderStatus status,
                                                     @PageableDefault(size = 20) Pageable pageable) {
        return service.myJobs(status, pageable);
    }

    @GetMapping("/{id}")
    public TechnicianJob myJob(@PathVariable UUID id) {
        return service.myJob(id);
    }

    @PostMapping("/{id}/accept")
    public TechnicianJob accept(@PathVariable UUID id) {
        return service.accept(id);
    }

    @PostMapping("/{id}/decline")
    public TechnicianJob decline(@PathVariable UUID id, @Valid @RequestBody ReasonRequest body) {
        return service.decline(id, body.reason());
    }

    @PostMapping("/{id}/start")
    public TechnicianJob start(@PathVariable UUID id) {
        return service.start(id);
    }

    @PostMapping("/{id}/complete")
    public TechnicianJob complete(@PathVariable UUID id, @Valid @RequestBody CompleteRequest body) {
        return service.complete(id, body.notes());
    }
}
