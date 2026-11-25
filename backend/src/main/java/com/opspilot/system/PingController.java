package com.opspilot.system;

import java.time.Instant;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Tiny public endpoint the frontend calls to prove "browser -> Vite proxy -> Spring Boot" works.
 * Infrastructure health (database etc.) is reported by Actuator at /actuator/health.
 */
@RestController
@RequestMapping("/api/v1/system")
public class PingController {

    @GetMapping("/ping")
    public Map<String, Object> ping() {
        return Map.of(
                "service", "opspilot-backend",
                "status", "ok",
                "timestamp", Instant.now()
        );
    }
}
