package com.opspilot.billing;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.opspilot.common.exception.BusinessRuleViolationException;

/**
 * The only class that talks to Razorpay (D-082). Keys come from the environment; empty key = online payment is off.
 * TEST MODE ONLY: a live key is refused, so this build can never take real money by mistake.
 */
@Component
public class RazorpayGateway {

    private static final Logger log = LoggerFactory.getLogger(RazorpayGateway.class);

    private final String keyId;
    private final String keySecret;
    private final String webhookSecret;
    private final URI baseUrl;
    private final ObjectMapper json;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    public RazorpayGateway(@Value("${opspilot.payments.razorpay.key-id:}") String keyId,
                           @Value("${opspilot.payments.razorpay.key-secret:}") String keySecret,
                           @Value("${opspilot.payments.razorpay.webhook-secret:}") String webhookSecret,
                           @Value("${opspilot.payments.razorpay.base-url:https://api.razorpay.com}") String baseUrl,
                           ObjectMapper json) {
        boolean live = keyId.startsWith("rzp_live_");
        if (live) {
            log.error("Razorpay LIVE key configured: refused. This build accepts test keys (rzp_test_...) only; online payment is off.");
        }
        boolean usable = !live && !keyId.isBlank() && !keySecret.isBlank();
        this.keyId = usable ? keyId : "";
        this.keySecret = usable ? keySecret : "";
        this.webhookSecret = webhookSecret;
        this.baseUrl = URI.create(baseUrl.endsWith("/") ? baseUrl : baseUrl + "/");
        this.json = json;
        log.info("Online payment (Razorpay test mode): {}", usable ? "on" : "off");
    }

    public boolean enabled() {
        return !keyId.isEmpty();
    }

    /** Public key id; the browser needs it to open the checkout. Never the secret. */
    public String keyId() {
        return keyId;
    }

    public record Order(String id, long amountPaise, String currency) {
    }

    /** POST /v1/orders. Amount in paise. The receipt and notes help find the payment in the Razorpay dashboard. */
    public Order createOrder(long amountPaise, String currency, String receipt, Map<String, String> notes) {
        if (!enabled()) {
            throw new BusinessRuleViolationException("Online payment is not switched on for this organization");
        }
        String body = json.writeValueAsString(Map.of("amount", amountPaise, "currency", currency, "receipt", receipt, "notes", notes));
        HttpRequest request = HttpRequest.newBuilder(baseUrl.resolve("v1/orders"))
                .timeout(Duration.ofSeconds(15))
                .header("Authorization", "Basic " + Base64.getEncoder().encodeToString((keyId + ":" + keySecret).getBytes(StandardCharsets.UTF_8)))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        HttpResponse<String> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (java.io.IOException e) {
            log.warn("Razorpay order call failed: {}", e.toString());
            throw new PaymentProviderException();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new PaymentProviderException();
        }
        if (response.statusCode() / 100 != 2) {
            // the body can say why (bad key, amount); never log the key itself
            log.warn("Razorpay order refused: HTTP {} {}", response.statusCode(), abbreviate(response.body()));
            throw new PaymentProviderException();
        }
        JsonNode o = json.readTree(response.body());
        return new Order(o.path("id").asString(), o.path("amount").asLong(), o.path("currency").asString());
    }

    /** Checkout success handler: signature = HMAC-SHA256(order_id + "|" + payment_id, key secret). */
    public boolean checkoutSignatureValid(String orderId, String paymentId, String signature) {
        return enabled() && matches(hmac(keySecret, orderId + "|" + paymentId), signature);
    }

    /** Webhook: X-Razorpay-Signature = HMAC-SHA256(raw body, webhook secret). */
    public boolean webhookSignatureValid(byte[] rawBody, String signature) {
        return !webhookSecret.isBlank() && matches(hmac(webhookSecret, rawBody), signature);
    }

    static String hmac(String secret, String data) {
        return hmac(secret, data.getBytes(StandardCharsets.UTF_8));
    }

    static String hmac(String secret, byte[] data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(data));
        } catch (java.security.GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Constant-time comparison, so the time taken doesn't leak how much of a guess was right. */
    private static boolean matches(String expected, String given) {
        return given != null && MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), given.getBytes(StandardCharsets.UTF_8));
    }

    private static String abbreviate(String s) {
        return s == null ? "" : s.length() > 300 ? s.substring(0, 300) + "…" : s;
    }

    /** Razorpay is down or refused: the customer can try again or pay another way. 502 to the client. */
    public static class PaymentProviderException extends com.opspilot.common.exception.OpsPilotException {
        public PaymentProviderException() {
            super(com.opspilot.common.exception.ErrorCode.PAYMENT_PROVIDER_UNAVAILABLE, "The payment service is not reachable right now. Try again in a minute, or pay another way.");
        }
    }
}
