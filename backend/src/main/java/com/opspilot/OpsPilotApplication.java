package com.opspilot;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;

/**
 * Entry point of the OpsPilot backend.
 *
 * Because this class lives in the root package "com.opspilot", component scanning
 * automatically finds every @Component/@Service/@RestController in all
 * feature packages below it (com.opspilot.customer, com.opspilot.workorder, ...).
 *
 * UserDetailsServiceAutoConfiguration is excluded so Spring Boot does not create a
 * default in-memory "user" with a random password. Real users (stored in PostgreSQL)
 * arrive in the authentication milestone.
 */
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class OpsPilotApplication {

    public static void main(String[] args) {
        SpringApplication.run(OpsPilotApplication.class, args);
    }
}
