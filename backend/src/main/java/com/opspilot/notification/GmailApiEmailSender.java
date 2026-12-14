package com.opspilot.notification;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.Properties;
import java.util.stream.Collectors;

import jakarta.mail.Message;
import jakarta.mail.Session;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * Sends through the Gmail API over HTTPS (opspilot.mail.mode=gmail-api). For hosts that block the SMTP ports, such as
 * Render's free plan: same Gmail account as SMTP, but port 443 only.
 *
 * Auth is OAuth 2.0 with a long-lived refresh token (scope gmail.send only: it can send, never read the mailbox).
 * A short-lived access token is fetched from Google when needed and reused until shortly before it expires.
 * scripts/gmail-oauth.mjs gets the refresh token once on a laptop.
 */
final class GmailApiEmailSender implements EmailSender {

    static final URI GOOGLE_TOKEN_URI = URI.create("https://oauth2.googleapis.com/token");
    static final URI GMAIL_SEND_URI = URI.create("https://gmail.googleapis.com/gmail/v1/users/me/messages/send");
    private static final Duration TIMEOUT = Duration.ofSeconds(10);

    private final String clientId;
    private final String clientSecret;
    private final String refreshToken;
    private final String fromHeader;
    private final URI tokenUri;
    private final URI sendUri;
    private final Clock clock;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();
    private final ObjectMapper json = JsonMapper.builder().build();

    private String accessToken;
    private Instant accessTokenExpiresAt = Instant.MIN;

    GmailApiEmailSender(String clientId, String clientSecret, String refreshToken, String fromHeader,
                        URI tokenUri, URI sendUri, Clock clock) {
        this.clientId = clientId;
        this.clientSecret = clientSecret;
        this.refreshToken = refreshToken;
        this.fromHeader = fromHeader;
        this.tokenUri = tokenUri;
        this.sendUri = sendUri;
        this.clock = clock;
    }

    @Override
    public String channel() {
        return "GMAIL";
    }

    @Override
    public void send(String to, String subject, String body) {
        String raw = Base64.getUrlEncoder().encodeToString(mime(to, subject, body));
        String payload = json.writeValueAsString(Map.of("raw", raw));
        HttpResponse<String> response = post(sendUri, "application/json", payload, accessToken(false));
        if (response.statusCode() == 401) {
            // revoked or expired early: one retry with a fresh token
            response = post(sendUri, "application/json", payload, accessToken(true));
        }
        if (response.statusCode() / 100 != 2) {
            throw new IllegalStateException("Gmail API refused the email: HTTP " + response.statusCode() + " "
                    + errorOf(response.body()));
        }
    }

    private synchronized String accessToken(boolean forceNew) {
        Instant now = clock.instant();
        if (!forceNew && accessToken != null && now.isBefore(accessTokenExpiresAt)) {
            return accessToken;
        }
        String form = Map.of("grant_type", "refresh_token", "client_id", clientId, "client_secret", clientSecret,
                        "refresh_token", refreshToken).entrySet().stream()
                .map(e -> e.getKey() + "=" + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
        HttpResponse<String> response = post(tokenUri, "application/x-www-form-urlencoded", form, null);
        if (response.statusCode() != 200) {
            // invalid_grant = the refresh token was revoked, or expired because the Google app is still in "Testing"
            throw new IllegalStateException("Google refused the Gmail refresh token: HTTP " + response.statusCode() + " "
                    + errorOf(response.body()) + ". Run scripts/gmail-oauth.mjs again for a new OPSPILOT_GMAIL_REFRESH_TOKEN.");
        }
        JsonNode token = json.readTree(response.body());
        accessToken = token.path("access_token").asString();
        // renew a minute early so a token never expires halfway through a send
        accessTokenExpiresAt = now.plusSeconds(Math.max(0, token.path("expires_in").asLong(3600) - 60));
        return accessToken;
    }

    private HttpResponse<String> post(URI uri, String contentType, String body, String bearer) {
        HttpRequest.Builder request = HttpRequest.newBuilder(uri).timeout(TIMEOUT)
                .header("Content-Type", contentType)
                .POST(HttpRequest.BodyPublishers.ofString(body));
        if (bearer != null) {
            request.header("Authorization", "Bearer " + bearer);
        }
        try {
            return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while calling " + uri.getHost(), e);
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Cannot reach " + uri.getHost() + ": " + e.getMessage(), e);
        }
    }

    /** A normal text email, UTF-8 so Hindi subjects and bodies arrive intact. */
    byte[] mime(String to, String subject, String body) {
        try {
            MimeMessage message = new MimeMessage(Session.getInstance(new Properties()));
            message.setFrom(new InternetAddress(fromHeader, true));
            message.setRecipient(Message.RecipientType.TO, new InternetAddress(to, true));
            message.setSubject(subject, "UTF-8");
            message.setText(body, "UTF-8");
            message.setSentDate(java.util.Date.from(clock.instant()));
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            message.writeTo(out);
            return out.toByteArray();
        } catch (Exception e) {
            throw new IllegalStateException("Cannot build the email to " + MailConfig.mask(to) + ": " + e.getMessage(), e);
        }
    }

    /** Google's short error text only (never echoes our request, so no token can end up in a log). */
    private String errorOf(String body) {
        try {
            JsonNode node = json.readTree(body);
            JsonNode error = node.path("error");
            if (error.isObject()) {
                return error.path("message").asString("");
            }
            return (error.asString("") + " " + node.path("error_description").asString("")).trim();
        } catch (RuntimeException e) {
            return "";
        }
    }
}
