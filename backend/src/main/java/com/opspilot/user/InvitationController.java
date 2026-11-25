package com.opspilot.user;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Public endpoint: whoever holds a valid invitation token may set the password for that one user. */
@RestController
public class InvitationController {

    private final UserInvitationService invitationService;

    public InvitationController(UserInvitationService invitationService) {
        this.invitationService = invitationService;
    }

    @PostMapping("/api/v1/invitations/accept")
    public ResponseEntity<Void> accept(@Valid @RequestBody AcceptInvitationRequest request) {
        invitationService.accept(request.token(), request.password());
        return ResponseEntity.noContent().build();
    }

    /** Password policy: 12-128 characters. Length beats complexity rules (NIST SP 800-63B). */
    public record AcceptInvitationRequest(
            @NotBlank @Size(max = 100) String token,
            @NotBlank @Size(min = 12, max = 128) String password) {

        @Override
        public String toString() {
            return "AcceptInvitationRequest[token=***, password=***]";
        }
    }
}
