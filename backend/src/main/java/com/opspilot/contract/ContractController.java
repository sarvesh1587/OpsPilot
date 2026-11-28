package com.opspilot.contract;

import java.util.UUID;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import com.opspilot.common.web.PageResponse;
import com.opspilot.contract.ContractDtos.Cancel;
import com.opspilot.contract.ContractDtos.ContractSummary;
import com.opspilot.contract.ContractDtos.ContractView;
import com.opspilot.contract.ContractDtos.CreateContract;
import com.opspilot.contract.ContractDtos.UpdateContract;
import com.opspilot.contract.ContractDtos.VersionBody;

/** AMC contracts: the office manages them (ADMIN, MANAGER), the customer reads its own in the portal. */
@RestController
public class ContractController {

    private final ContractService service;

    public ContractController(ContractService service) {
        this.service = service;
    }

    @GetMapping("/api/v1/contracts")
    @PreAuthorize("hasRole('MANAGER')")
    public PageResponse<ContractSummary> list(@RequestParam(required = false) String status,
                                              @RequestParam(required = false) UUID customerId,
                                              @RequestParam(defaultValue = "0") int page,
                                              @RequestParam(defaultValue = "20") int size) {
        return service.list(status, customerId, page, size);
    }

    @GetMapping("/api/v1/contracts/{id}")
    @PreAuthorize("hasRole('MANAGER')")
    public ContractView get(@PathVariable UUID id) {
        return service.get(id);
    }

    @PostMapping("/api/v1/contracts")
    @PreAuthorize("hasRole('MANAGER')")
    @ResponseStatus(HttpStatus.CREATED)
    public ContractView create(@Valid @RequestBody CreateContract body) {
        return service.create(body);
    }

    @PutMapping("/api/v1/contracts/{id}")
    @PreAuthorize("hasRole('MANAGER')")
    public ContractView update(@PathVariable UUID id, @Valid @RequestBody UpdateContract body) {
        return service.update(id, body);
    }

    @PostMapping("/api/v1/contracts/{id}/cancel")
    @PreAuthorize("hasRole('MANAGER')")
    public ContractView cancel(@PathVariable UUID id, @Valid @RequestBody Cancel body) {
        return service.cancel(id, body.version(), body.reason());
    }

    @PostMapping("/api/v1/contracts/{id}/next-visit")
    @PreAuthorize("hasRole('MANAGER')")
    public ContractView nextVisit(@PathVariable UUID id, @Valid @RequestBody VersionBody body) {
        return service.createNextVisit(id, body.version());
    }

    @GetMapping("/api/v1/portal/contracts")
    @PreAuthorize("hasRole('CUSTOMER')")
    public PageResponse<ContractSummary> mine(@RequestParam(defaultValue = "0") int page,
                                              @RequestParam(defaultValue = "20") int size) {
        return service.listMine(page, size);
    }

    @GetMapping("/api/v1/portal/contracts/{id}")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ContractView myContract(@PathVariable UUID id) {
        return service.getMine(id);
    }
}
