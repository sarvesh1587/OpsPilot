package com.opspilot.common.config;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * One injectable Clock instead of calling Instant.now() everywhere.
 * Tests can replace it with Clock.fixed(...) to check expiry logic without waiting.
 */
@Configuration
public class TimeConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
