package com.opspilot.tenant;

import java.util.Locale;
import java.util.Map;
import java.util.Set;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.opspilot.common.exception.ConflictException;
import com.opspilot.common.exception.ResourceNotFoundException;
import com.opspilot.common.validation.ValidTimeZone;
import com.opspilot.tenant.dto.CreateTenantRequest;

/**
 * Company self-signup (D-073): anyone can register an organization with a code they choose. The first ADMIN gets the
 * usual setup link BY EMAIL ONLY: the response never contains it, so creating an account proves you own the address.
 * Public endpoints, limited per IP by the rate-limit filter (D-074). opspilot.signup.enabled=false turns it off.
 */
@RestController
public class SignupController {

    /** Codes that would look official or clash with app paths. */
    static final Set<String> RESERVED = Set.of("admin", "api", "app", "www", "platform", "login", "signup", "support",
            "help", "root", "system", "opspilot", "demo-admin", "mail", "status");

    private final TenantService tenants;
    private final TenantRepository repository;
    private final boolean enabled;

    public SignupController(TenantService tenants, TenantRepository repository,
                            @Value("${opspilot.signup.enabled:true}") boolean enabled) {
        this.tenants = tenants;
        this.repository = repository;
        this.enabled = enabled;
    }

    public record SignupRequest(
            @NotBlank @Size(max = 150) String organizationName,
            @NotBlank @Pattern(regexp = "^[A-Za-z0-9][A-Za-z0-9-]{1,38}[A-Za-z0-9]$",
                    message = "3-40 letters, digits or hyphens; must start and end with a letter or digit") String code,
            @NotBlank @ValidTimeZone String timeZone,
            @NotBlank @Size(max = 150) String fullName,
            @NotBlank @Email @Size(max = 254) String email) {
    }

    @PostMapping("/api/v1/signup")
    public ResponseEntity<Map<String, String>> signup(@Valid @RequestBody SignupRequest body) {
        requireEnabled();
        String code = body.code().trim().toLowerCase(Locale.ROOT);
        if (RESERVED.contains(code)) {
            throw new ConflictException("Organization code '" + code + "' is not available");
        }
        // the setup link in the result is deliberately dropped: it only travels by email
        tenants.create(new CreateTenantRequest(code, body.organizationName(), body.timeZone(), body.email(), null,
                new CreateTenantRequest.AdminInvite(body.fullName(), body.email())));
        return ResponseEntity.accepted().body(Map.of("code", code,
                "message", "Check your email for the link to set your password."));
    }

    @GetMapping("/api/v1/signup/code-available")
    public Map<String, Object> codeAvailable(@RequestParam String code) {
        requireEnabled();
        String c = code.trim().toLowerCase(Locale.ROOT);
        boolean valid = c.matches("^[a-z0-9][a-z0-9-]{1,38}[a-z0-9]$");
        return Map.of("code", c, "available", valid && !RESERVED.contains(c) && !repository.existsByCode(c));
    }

    private void requireEnabled() {
        if (!enabled) {
            throw new ResourceNotFoundException("Page", "signup");
        }
    }
}
