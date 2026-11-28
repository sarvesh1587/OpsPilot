package com.opspilot.notification;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * A tiny SMTP server for tests: speaks just enough of the protocol (EHLO, AUTH PLAIN/LOGIN, MAIL, RCPT, DATA) for
 * Jakarta Mail to deliver a message. Remembers each message and the login used, so a test can check what a real
 * mail server would have received. Plain text only (no STARTTLS), so tests set opspilot.mail.smtp.starttls=false.
 */
final class FakeSmtpServer implements AutoCloseable {

    record Received(String login, String from, String to, String data) {
    }

    final ConcurrentLinkedQueue<Received> messages = new ConcurrentLinkedQueue<>();
    private final ServerSocket socket;
    /** Tests may change it to act like a server that rejects the app's password. */
    volatile String acceptedPassword;

    FakeSmtpServer(String acceptedPassword) throws IOException {
        this.acceptedPassword = acceptedPassword;
        this.socket = new ServerSocket(0);
        Thread t = new Thread(this::acceptLoop, "fake-smtp");
        t.setDaemon(true);
        t.start();
    }

    int port() {
        return socket.getLocalPort();
    }

    private void acceptLoop() {
        while (!socket.isClosed()) {
            try (Socket client = socket.accept()) {
                handle(client);
            } catch (IOException ignored) {
                // closed or client hung up
            }
        }
    }

    private void handle(Socket client) throws IOException {
        var in = new BufferedReader(new InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8));
        OutputStream out = client.getOutputStream();
        reply(out, "220 fake-smtp ready");
        String login = null;
        String from = null;
        String to = null;
        String line;
        while ((line = in.readLine()) != null) {
            String upper = line.toUpperCase();
            if (upper.startsWith("EHLO") || upper.startsWith("HELO")) {
                reply(out, "250-fake-smtp\r\n250 AUTH PLAIN LOGIN");
            } else if (upper.startsWith("AUTH PLAIN")) {
                String b64 = line.length() > 11 ? line.substring(11).trim() : "";
                if (b64.isEmpty()) {
                    reply(out, "334 ");
                    b64 = in.readLine();
                }
                String[] parts = new String(Base64.getDecoder().decode(b64), StandardCharsets.UTF_8).split("\0");
                login = checkLogin(out, parts[1], parts[2]);
            } else if (upper.startsWith("AUTH LOGIN")) {
                reply(out, "334 VXNlcm5hbWU6");
                String user = decode(in.readLine());
                reply(out, "334 UGFzc3dvcmQ6");
                login = checkLogin(out, user, decode(in.readLine()));
            } else if (upper.startsWith("MAIL FROM:")) {
                from = line.substring(10).trim();
                reply(out, "250 OK");
            } else if (upper.startsWith("RCPT TO:")) {
                to = line.substring(8).trim();
                reply(out, "250 OK");
            } else if (upper.equals("DATA")) {
                reply(out, "354 End data with <CR><LF>.<CR><LF>");
                StringBuilder data = new StringBuilder();
                String d;
                while ((d = in.readLine()) != null && !d.equals(".")) {
                    data.append(d).append('\n');
                }
                messages.add(new Received(login, from, to, data.toString()));
                reply(out, "250 OK queued");
            } else if (upper.equals("QUIT")) {
                reply(out, "221 Bye");
                return;
            } else {
                reply(out, "250 OK");
            }
        }
    }

    private String checkLogin(OutputStream out, String user, String password) throws IOException {
        if (acceptedPassword.equals(password)) {
            reply(out, "235 Authentication successful");
            return user;
        }
        reply(out, "535 5.7.8 Username and Password not accepted");
        return null;
    }

    private static String decode(String b64) {
        return new String(Base64.getDecoder().decode(b64.trim()), StandardCharsets.UTF_8);
    }

    private static void reply(OutputStream out, String text) throws IOException {
        out.write((text + "\r\n").getBytes(StandardCharsets.UTF_8));
        out.flush();
    }

    @Override
    public void close() throws IOException {
        socket.close();
    }
}
