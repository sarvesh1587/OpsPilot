package com.opspilot;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration;

/**
 * Entry point of the OpsPilot backend.
 *
 * Because this class lives in the root package "com.opspilot", component scanning
 * automatically finds every @Component/@Service/@RestController in all
 * feature packages below it (com.opspilot.customer, com.opspilot.workorder, ...).
 *
 * UserDetailsServiceAutoConfiguration is excluded so Spring Boot does not create a
 * default in-memory "user" with a random password. Real users live in PostgreSQL and log in
 * through the auth module with JWTs.
 */
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
@ConfigurationPropertiesScan // registers @ConfigurationProperties records such as AuthProperties
public class OpsPilotApplication {

    public static void main(String[] args) {
        SpringApplication.run(OpsPilotApplication.class, args);
    }
}
