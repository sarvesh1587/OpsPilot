package com.opspilot.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Gmail API sending against a tiny local stand-in for Google's token and send endpoints (no network). */
class GmailApiEmailSenderTest {

    private HttpServer google;
    private final List<String> tokenRequests = new CopyOnWriteArrayList<>();
    private final List<String> sendAuth = new CopyOnWriteArrayList<>();
    private final List<String> sentRaw = new CopyOnWriteArrayList<>();
    private final AtomicInteger tokenStatus = new AtomicInteger(200);
    private final AtomicInteger sendStatus = new AtomicInteger(200);
    private final AtomicInteger tokenCounter = new AtomicInteger();

    @BeforeEach
    void startFakeGoogle() throws IOException {
        google = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        google.createContext("/token", ex -> {
            tokenRequests.add(body(ex));
            reply(ex, tokenStatus.get(), tokenStatus.get() == 200
                    ? "{\"access_token\":\"at-" + tokenCounter.incrementAndGet() + "\",\"expires_in\":3599}"
                    : "{\"error\":\"invalid_grant\",\"error_description\":\"Token has been expired or revoked.\"}");
        });
        google.createContext("/send", ex -> {
            sendAuth.add(ex.getRequestHeaders().getFirst("Authorization"));
            sentRaw.add(body(ex));
            reply(ex, sendStatus.get(), sendStatus.get() == 200 ? "{\"id\":\"m1\"}"
                    : "{\"error\":{\"code\":" + sendStatus.get() + ",\"message\":\"Nope\"}}");
        });
        google.start();
    }

    @AfterEach
    void stop() {
        google.stop(0);
    }

    private GmailApiEmailSender sender() {
        String base = "http://127.0.0.1:" + google.getAddress().getPort();
        return MailConfig.gmailApiSender(" id ", "secret", "refresh-1", "me@gmail.com", "Cool Air",
                URI.create(base + "/token"), URI.create(base + "/send"), Clock.systemUTC());
    }

    @Test
    void sendsAUtf8EmailAndReusesTheAccessToken() {
        GmailApiEmailSender sender = sender();
        sender.send("asha@coolair.in", "आपका स्वागत है", "Hello Asha,\nwelcome.");
        sender.send("ravi@coolair.in", "Second", "Body");

        assertThat(tokenRequests).hasSize(1);
        assertThat(tokenRequests.getFirst()).contains("grant_type=refresh_token", "client_id=id", "refresh_token=refresh-1");
        assertThat(sendAuth).containsOnly("Bearer at-1");
        String json = sentRaw.getFirst();
        String raw = json.substring(json.indexOf(":\"") + 2, json.lastIndexOf('"'));
        String mime = new String(Base64.getUrlDecoder().decode(raw), StandardCharsets.UTF_8);
        assertThat(mime).contains("To: asha@coolair.in", "From: Cool Air <me@gmail.com>", "Subject: =?UTF-8?");
    }

    @Test
    void anExpiredAccessTokenIsRenewedOnce() {
        GmailApiEmailSender sender = sender();
        sender.send("asha@coolair.in", "One", "x");
        sendStatus.set(401);
        assertThatThrownBy(() -> sender.send("asha@coolair.in", "Two", "x"))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("HTTP 401");
        assertThat(tokenRequests).hasSize(2); // retried with a fresh token before giving up
        assertThat(sendAuth).containsExactly("Bearer at-1", "Bearer at-1", "Bearer at-2");
    }

    @Test
    void aRevokedRefreshTokenSaysWhatToDo() {
        tokenStatus.set(400);
        assertThatThrownBy(() -> sender().send("asha@coolair.in", "One", "x"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("invalid_grant")
                .hasMessageContaining("gmail-oauth.mjs")
                .hasMessageNotContaining("refresh-1")
                .hasMessageNotContaining("secret");
        assertThat(sentRaw).isEmpty();
    }

    private static String body(HttpExchange ex) throws IOException {
        return new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
    }

    private static void reply(HttpExchange ex, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", "application/json");
        ex.sendResponseHeaders(status, bytes.length);
        ex.getResponseBody().write(bytes);
        ex.close();
    }
}
