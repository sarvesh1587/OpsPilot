package com.opspilot.tenant;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import com.opspilot.common.exception.ConflictException;
import com.opspilot.common.exception.ResourceNotFoundException;
import com.opspilot.common.security.CurrentUserProvider;

/**
 * "Your organization" (D-076): the caller's OWN organization, taken from the token, never from the URL or body.
 * Everyone in the organization can read it (it is what their invoices show); only an ADMIN can change it.
 */
@RestController
public class OrganizationController {

    private final TenantRepository tenants;
    private final CurrentUserProvider currentUser;

    public OrganizationController(TenantRepository tenants, CurrentUserProvider currentUser) {
        this.tenants = tenants;
        this.currentUser = currentUser;
    }

    public record Profile(String code, String name, String timeZone, String contactEmail, String contactPhone,
                          String address, String taxId, String invoiceNote, long version) {
        static Profile of(Tenant t) {
            return new Profile(t.getCode(), t.getName(), t.getTimeZone(), t.getContactEmail(), t.getContactPhone(),
                    t.getAddress(), t.getTaxId(), t.getInvoiceNote(), t.getVersion());
        }
    }

    public record UpdateProfile(@NotBlank @Size(max = 150) String name,
                                @Email @Size(max = 254) String contactEmail,
                                @Size(max = 30) String contactPhone,
                                @Size(max = 300) String address,
                                @Size(max = 30) String taxId,
                                @Size(max = 1000) String invoiceNote,
                                @NotNull @PositiveOrZero Long version) {
    }

    @GetMapping("/api/v1/organization")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'TECHNICIAN', 'CUSTOMER')")
    @Transactional(readOnly = true)
    public Profile get() {
        return Profile.of(own());
    }

    @PutMapping("/api/v1/organization")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public Profile update(@Valid @RequestBody UpdateProfile body) {
        Tenant t = own();
        if (!java.util.Objects.equals(t.getVersion(), body.version())) {
            throw new ConflictException("The organization details were changed by someone else. Reload and try again.");
        }
        t.updateProfile(body.name(), body.contactEmail(), body.contactPhone(), body.address(), body.taxId(),
                body.invoiceNote());
        return Profile.of(tenants.saveAndFlush(t));
    }

    private Tenant own() {
        return tenants.findById(currentUser.require().requireTenantId())
                .orElseThrow(() -> new ResourceNotFoundException("Organization", "current"));
    }
}
