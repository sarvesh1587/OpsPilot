package com.opspilot.common.config;

import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.boot.web.server.context.WebServerInitializedEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.stereotype.Component;

/**
 * Remembers the port the separate management server really listens on (D-046).
 *
 * <p>Why not just read {@code management.server.port}? Because tests use port 0 ("pick any free port"), and the
 * real port is only known after the server starts. The management server lives in a child context whose
 * "server namespace" is {@code management}; its start event also reaches this (parent) context.
 * Until it starts the value is -1, which matches no request, so metrics stay closed by default.
 */
@Component
public class ManagementPort implements ApplicationListener<WebServerInitializedEvent> {

    private volatile int port = -1;

    @Override
    public void onApplicationEvent(WebServerInitializedEvent event) {
        if ("management".equals(WebServerApplicationContext.getServerNamespace(event.getApplicationContext()))) {
            port = event.getWebServer().getPort();
        }
    }

    public boolean matches(int localPort) {
        return port > 0 && localPort == port;
    }
}
