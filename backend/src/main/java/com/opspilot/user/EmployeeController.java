package com.opspilot.user;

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
import com.opspilot.common.web.PageResponse;
import com.opspilot.user.dto.EmployeeInvitationResponse;
import com.opspilot.user.dto.EmployeeResponse;
import com.opspilot.user.dto.InviteEmployeeRequest;
import com.opspilot.user.dto.UpdateEmployeeRequest;
import com.opspilot.user.dto.VersionRequest;

/**
 * Employee management inside the caller's organization. Contract: API_DOCUMENTATION.md section 6.
 *
 * hasRole('MANAGER') also admits ADMIN through the role hierarchy (D-014). SUPER_ADMIN has neither role,
 * so platform operators can't reach tenant data through these endpoints.
 */
@RestController
@RequestMapping("/api/v1/users")
public class EmployeeController {

    private final EmployeeService employeeService;

    public EmployeeController(EmployeeService employeeService) {
        this.employeeService = employeeService;
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<EmployeeInvitationResponse> invite(@Valid @RequestBody InviteEmployeeRequest request) {
        EmployeeInvitationResponse response = employeeService.invite(request);
        return ResponseEntity.created(URI.create("/api/v1/users/" + response.employee().id()))
                .header("Cache-Control", "no-store")
                .body(response);
    }

    /** Managers need the list too (e.g. to pick technicians for a work order later). */
    @GetMapping
    @PreAuthorize("hasRole('MANAGER')")
    public PageResponse<EmployeeResponse> list(@RequestParam(required = false) UserRole role,
                                               @RequestParam(required = false) UserStatus status,
                                               @PageableDefault(size = 20) Pageable pageable) {
        return employeeService.list(role, status, pageable);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasRole('MANAGER')")
    public EmployeeResponse get(@PathVariable UUID id) {
        return employeeService.get(id);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public EmployeeResponse update(@PathVariable UUID id, @Valid @RequestBody UpdateEmployeeRequest request) {
        return employeeService.update(id, request);
    }

    /** Actions as sub-resources ("POST .../disable") read clearer than PATCHing a status field with side effects. */
    @PostMapping("/{id}/disable")
    @PreAuthorize("hasRole('ADMIN')")
    public EmployeeResponse disable(@PathVariable UUID id, @Valid @RequestBody VersionRequest request) {
        return employeeService.disable(id, request.version());
    }

    @PostMapping("/{id}/enable")
    @PreAuthorize("hasRole('ADMIN')")
    public EmployeeResponse enable(@PathVariable UUID id, @Valid @RequestBody VersionRequest request) {
        return employeeService.enable(id, request.version());
    }

    @PostMapping("/{id}/invitation")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<EmployeeInvitationResponse> resendInvitation(@PathVariable UUID id) {
        return ResponseEntity.ok().header("Cache-Control", "no-store").body(employeeService.resendInvitation(id));
    }
}
