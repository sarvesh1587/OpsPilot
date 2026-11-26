package com.opspilot.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import com.opspilot.TestcontainersConfiguration;
import com.opspilot.tenant.Tenant;
import com.opspilot.tenant.TenantRepository;
import com.opspilot.user.User;
import com.opspilot.user.UserRepository;
import com.opspilot.user.UserRole;

/** D-056: expired refresh-token families are deleted whole; a family with any live token is kept whole. */
@SpringBootTest
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class RefreshTokenCleanupTest {

    @Autowired private RefreshTokenCleanup cleanup;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private TenantRepository tenants;
    @Autowired private UserRepository users;

    private UUID userId;

    @BeforeEach
    void setUp() {
        jdbc.execute("TRUNCATE refresh_tokens, user_invitations, users, tenants CASCADE");
        Tenant t = tenants.save(Tenant.register("coolair", "Cool Air", "Asia/Kolkata", null, null));
        userId = users.save(User.createTenantUser(t.getId(), "ravi@coolair.in", "x", "Ravi", UserRole.MANAGER)).getId();
    }

    @Test
    void deletesOnlyFamiliesThatAreCompletelyExpired() {
        Instant now = Instant.now();
        UUID dead = UUID.randomUUID();
        token(dead, now.minus(Duration.ofDays(10)));
        token(dead, now.minus(Duration.ofDays(3)));

        // old rotated token expired long ago, but its family still has a live token: keep both (reuse detection)
        UUID alive = UUID.randomUUID();
        token(alive, now.minus(Duration.ofDays(10)));
        token(alive, now.plus(Duration.ofDays(5)));

        // expired only hours ago: still inside the grace day
        UUID recent = UUID.randomUUID();
        token(recent, now.minus(Duration.ofHours(2)));

        assertThat(cleanup.cleanup()).isEqualTo(2);
        assertThat(count(dead)).isZero();
        assertThat(count(alive)).isEqualTo(2);
        assertThat(count(recent)).isEqualTo(1);
    }

    private void token(UUID family, Instant expiresAt) {
        jdbc.update("INSERT INTO refresh_tokens (id, user_id, token_hash, family_id, expires_at, created_at) VALUES (?,?,?,?,?,?)",
                UUID.randomUUID(), userId, UUID.randomUUID().toString().replace("-", ""), family,
                Timestamp.from(expiresAt), Timestamp.from(expiresAt.minus(Duration.ofDays(7))));
    }

    private int count(UUID family) {
        return jdbc.queryForObject("SELECT count(*) FROM refresh_tokens WHERE family_id = ?", Integer.class, family);
    }
}
