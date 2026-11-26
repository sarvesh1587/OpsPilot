package com.opspilot.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import com.opspilot.TestcontainersConfiguration;
import com.opspilot.tenant.Tenant;
import com.opspilot.tenant.TenantRepository;
import com.opspilot.user.User;
import com.opspilot.user.UserRepository;
import com.opspilot.user.UserRole;

/** Brute-force protection on login (D-044): 5 failures in 15 minutes lock that organization+email for 15 minutes. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class LoginThrottleIntegrationTest {

    private static final String PASSWORD = "correct-horse-battery";

    @Autowired private MockMvc mockMvc;
    @Autowired private TenantRepository tenantRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        jdbc.execute("TRUNCATE login_throttle, refresh_tokens, user_invitations, users, tenants CASCADE");
        Tenant coolAir = tenantRepository.save(Tenant.register("coolair", "Cool Air", "Asia/Kolkata", null, null));
        String hash = passwordEncoder.encode(PASSWORD);
        userRepository.save(User.createTenantUser(coolAir.getId(), "ravi@coolair.in", hash, "Ravi", UserRole.MANAGER));
        userRepository.save(User.createTenantUser(coolAir.getId(), "asha@coolair.in", hash, "Asha", UserRole.ADMIN));
    }

    @Test
    void fiveFailuresLockTheAccountKeyEvenForTheRightPassword() throws Exception {
        for (int i = 0; i < 5; i++) {
            login("coolair", "ravi@coolair.in", "wrong-password").andExpect(status().isUnauthorized());
        }
        login("coolair", "ravi@coolair.in", PASSWORD)
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "900"))
                .andExpect(jsonPath("$.code").value("TOO_MANY_REQUESTS"))
                .andExpect(jsonPath("$.detail").value("Too many failed login attempts. Try again in 15 minute(s)."));
        // different letter case doesn't create a fresh key
        login("COOLAIR", "Ravi@CoolAir.in", PASSWORD).andExpect(status().isTooManyRequests());
        // only that key: a colleague in the same organization logs in normally
        login("coolair", "asha@coolair.in", PASSWORD).andExpect(status().isOk());
    }

    @Test
    void lockEndsAfterTheLockTime() throws Exception {
        for (int i = 0; i < 5; i++) {
            login("coolair", "ravi@coolair.in", "wrong-password");
        }
        login("coolair", "ravi@coolair.in", PASSWORD).andExpect(status().isTooManyRequests());
        jdbc.update("UPDATE login_throttle SET locked_until = now() - interval '1 second'"); // 15 minutes later
        login("coolair", "ravi@coolair.in", PASSWORD).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM login_throttle", Integer.class)).isZero();
    }

    @Test
    void successResetsTheCount() throws Exception {
        for (int i = 0; i < 4; i++) {
            login("coolair", "ravi@coolair.in", "wrong-password").andExpect(status().isUnauthorized());
        }
        login("coolair", "ravi@coolair.in", PASSWORD).andExpect(status().isOk());
        for (int i = 0; i < 4; i++) {
            login("coolair", "ravi@coolair.in", "wrong-password").andExpect(status().isUnauthorized());
        }
        login("coolair", "ravi@coolair.in", PASSWORD).andExpect(status().isOk());
    }

    /** An attacker can't tell real accounts from fake ones by watching who gets locked. */
    @Test
    void unknownAccountsAreLockedTheSameWayAndNoEmailIsStored() throws Exception {
        for (int i = 0; i < 5; i++) {
            login("coolair", "nobody@coolair.in", "x").andExpect(status().isUnauthorized());
            login("noorg", "ravi@coolair.in", "x").andExpect(status().isUnauthorized());
            platformLogin("nobody@platform.in").andExpect(status().isUnauthorized());
        }
        login("coolair", "nobody@coolair.in", "x").andExpect(status().isTooManyRequests());
        login("noorg", "ravi@coolair.in", "x").andExpect(status().isTooManyRequests());
        platformLogin("nobody@platform.in").andExpect(status().isTooManyRequests());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM login_throttle", Integer.class)).isEqualTo(3);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM login_throttle WHERE key_hash LIKE '%@%'", Integer.class))
                .isZero();
    }

    private ResultActions login(String org, String email, String password) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"organizationCode\":\"%s\",\"email\":\"%s\",\"password\":\"%s\"}".formatted(org, email, password)));
    }

    private ResultActions platformLogin(String email) throws Exception {
        return mockMvc.perform(post("/api/v1/platform/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"password\":\"wrong-password-123\"}".formatted(email)));
    }
}
