package com.opspilot.common.persistence;

import java.util.UUID;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.domain.AuditorAware;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;
import com.opspilot.common.security.CurrentUser;
import com.opspilot.common.security.CurrentUserProvider;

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
     * created_by / updated_by = id of the logged-in user from the JWT.
     * Anonymous operations (login itself, startup bootstrap) leave them NULL.
     */
    @Bean
    AuditorAware<UUID> currentAuditor() {
        CurrentUserProvider provider = new CurrentUserProvider();
        return () -> provider.current().map(CurrentUser::userId);
    }
}
