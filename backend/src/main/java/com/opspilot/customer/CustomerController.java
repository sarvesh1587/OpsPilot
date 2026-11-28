package com.opspilot.customer;

import java.net.URI;
import java.util.List;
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
import com.opspilot.common.web.PageResponse;
import com.opspilot.customer.dto.CustomerLoginInvitationResponse;
import com.opspilot.customer.dto.CustomerRequest;
import com.opspilot.customer.dto.CustomerResponse;
import com.opspilot.customer.dto.InviteCustomerLoginRequest;
import com.opspilot.customer.dto.UpdateCustomerRequest;
import com.opspilot.customer.dto.VersionRequest;
import com.opspilot.user.LoginAccount;

/**
 * Staff-side customer management. ADMIN and MANAGER (D-027, chosen by Sarvesh); hasRole('MANAGER') admits ADMIN
 * through the role hierarchy. Contract: API_DOCUMENTATION.md section 7.
 */
@RestController
@RequestMapping("/api/v1/customers")
@PreAuthorize("hasRole('MANAGER')")
public class CustomerController {

    private final CustomerService customerService;

    public CustomerController(CustomerService customerService) {
        this.customerService = customerService;
    }

    @PostMapping
    public ResponseEntity<CustomerResponse> create(@Valid @RequestBody CustomerRequest request) {
        CustomerResponse created = customerService.create(request);
        return ResponseEntity.created(URI.create("/api/v1/customers/" + created.id())).body(created);
    }

    @GetMapping
    public PageResponse<CustomerResponse> list(@RequestParam(required = false) String q,
                                               @RequestParam(required = false) CustomerType type,
                                               @RequestParam(required = false) CustomerStatus status,
                                               @PageableDefault(size = 20) Pageable pageable) {
        return customerService.list(q, type, status, pageable);
    }

    @GetMapping("/{id}")
    public CustomerResponse get(@PathVariable UUID id) {
        return customerService.get(id);
    }

    @PutMapping("/{id}")
    public CustomerResponse update(@PathVariable UUID id, @Valid @RequestBody UpdateCustomerRequest request) {
        return customerService.update(id, request);
    }

    /** Site pin (D-081): {latitude, longitude, version}; send both as null to remove it. */
    @PutMapping("/{id}/location")
    public CustomerResponse setLocation(@PathVariable UUID id, @Valid @RequestBody SiteLocation body) {
        return customerService.setLocation(id, body.latitude(), body.longitude(), body.version());
    }

    public record SiteLocation(
            @jakarta.validation.constraints.DecimalMin("-90") @jakarta.validation.constraints.DecimalMax("90") java.math.BigDecimal latitude,
            @jakarta.validation.constraints.DecimalMin("-180") @jakarta.validation.constraints.DecimalMax("180") java.math.BigDecimal longitude,
            @jakarta.validation.constraints.NotNull Long version) {
    }

    @PostMapping("/{id}/deactivate")
    public CustomerResponse deactivate(@PathVariable UUID id, @Valid @RequestBody VersionRequest request) {
        return customerService.deactivate(id, request.version());
    }

    @PostMapping("/{id}/activate")
    public CustomerResponse activate(@PathVariable UUID id, @Valid @RequestBody VersionRequest request) {
        return customerService.activate(id, request.version());
    }

    // ---------- logins of one customer ----------

    @GetMapping("/{id}/logins")
    public List<LoginAccount> listLogins(@PathVariable UUID id) {
        return customerService.listLogins(id);
    }

    @PostMapping("/{id}/logins")
    public ResponseEntity<CustomerLoginInvitationResponse> inviteLogin(
            @PathVariable UUID id, @Valid @RequestBody InviteCustomerLoginRequest request) {
        CustomerLoginInvitationResponse response = customerService.inviteLogin(id, request);
        return ResponseEntity.created(URI.create("/api/v1/customers/" + id + "/logins/" + response.login().id()))
                .header("Cache-Control", "no-store")
                .body(response);
    }

    @PostMapping("/{id}/logins/{userId}/disable")
    public LoginAccount disableLogin(@PathVariable UUID id, @PathVariable UUID userId,
                                     @Valid @RequestBody VersionRequest request) {
        return customerService.disableLogin(id, userId, request.version());
    }

    @PostMapping("/{id}/logins/{userId}/enable")
    public LoginAccount enableLogin(@PathVariable UUID id, @PathVariable UUID userId,
                                    @Valid @RequestBody VersionRequest request) {
        return customerService.enableLogin(id, userId, request.version());
    }

    @PostMapping("/{id}/logins/{userId}/invitation")
    public ResponseEntity<CustomerLoginInvitationResponse> resendInvitation(@PathVariable UUID id,
                                                                            @PathVariable UUID userId) {
        return ResponseEntity.ok().header("Cache-Control", "no-store")
                .body(customerService.resendLoginInvitation(id, userId));
    }
}
