package com.opspilot.billing;

import java.util.Map;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/** Online invoice payment, Razorpay TEST mode (D-082). Contract: API section 23. */
@RestController
public class OnlinePaymentController {

    private static final Logger log = LoggerFactory.getLogger(OnlinePaymentController.class);

    private final OnlinePaymentService service;

    public OnlinePaymentController(OnlinePaymentService service) {
        this.service = service;
    }

    @GetMapping("/api/v1/portal/online-payments")
    @PreAuthorize("hasRole('CUSTOMER')")
    public Map<String, Object> available() {
        return Map.of("enabled", service.enabled(), "testMode", true);
    }

    @PostMapping("/api/v1/portal/invoices/{id}/online-payment")
    @PreAuthorize("hasRole('CUSTOMER')")
    public OnlinePaymentService.Checkout start(@PathVariable UUID id) {
        return service.start(id);
    }

    public record Confirmation(@NotBlank @Size(max = 64) String orderId, @NotBlank @Size(max = 64) String paymentId,
                               @NotBlank @Size(max = 128) String signature) {
    }

    @PostMapping("/api/v1/portal/invoices/{id}/online-payment/confirm")
    @PreAuthorize("hasRole('CUSTOMER')")
    public OnlinePaymentService.Result confirm(@PathVariable UUID id, @Valid @RequestBody Confirmation body) {
        return service.confirm(id, body.orderId(), body.paymentId(), body.signature());
    }

    /** Called by Razorpay, not by a signed-in user: the HMAC signature over the raw body is the proof. */
    @PostMapping("/api/v1/webhooks/razorpay")
    public Map<String, String> webhook(@RequestBody byte[] body,
                                       @RequestHeader(name = "X-Razorpay-Signature", required = false) String signature) {
        String result = service.webhook(body, signature);
        log.info("Razorpay webhook: {}", result);
        return Map.of("result", result);
    }
}
