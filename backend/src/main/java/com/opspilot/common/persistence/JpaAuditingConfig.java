package com.opspilot.common.persistence;

import java.util.Optional;
import java.util.UUID;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.domain.AuditorAware;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;

/**
 * Turns on @CreatedDate / @LastModifiedDate / @CreatedBy / @LastModifiedBy.
 *
 * Kept in its own @Configuration class (not on OpsPilotApplication) so that test slices like
 * @WebMvcTest, which have no JPA, don't try to start auditing.
 */
@Configuration
@EnableJpaAuditing(auditorAwareRef = "currentAuditor")
public class JpaAuditingConfig {

    /**
     * Who is making the change? Until authentication exists there is no logged-in user,
     * so created_by / updated_by stay NULL. Milestone 2 replaces this with the user id from the JWT.
     */
    @Bean
    AuditorAware<UUID> currentAuditor() {
        return Optional::empty;
    }
}
