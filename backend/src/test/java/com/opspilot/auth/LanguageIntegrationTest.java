package com.opspilot.auth;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
import com.opspilot.TestcontainersConfiguration;
import com.opspilot.support.LoginHelper;
import com.opspilot.tenant.Tenant;
import com.opspilot.tenant.TenantRepository;
import com.opspilot.user.User;
import com.opspilot.user.UserRepository;
import com.opspilot.user.UserRole;

/** Each user picks their own screen language (D-080). */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class LanguageIntegrationTest {

    private static final String PASSWORD = "correct-horse-battery";

    @Autowired private MockMvc mockMvc;
    @Autowired private TenantRepository tenantRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        jdbc.execute("TRUNCATE refresh_tokens, users, tenants CASCADE");
        Tenant coolAir = tenantRepository.save(Tenant.register("coolair", "Cool Air", "Asia/Kolkata", null, null));
        String hash = passwordEncoder.encode(PASSWORD);
        userRepository.save(User.createTenantUser(coolAir.getId(), "tara@coolair.in", hash, "Tara", UserRole.TECHNICIAN));
        userRepository.save(User.createTenantUser(coolAir.getId(), "ravi@coolair.in", hash, "Ravi", UserRole.MANAGER));
    }

    @Test
    void aUserChoosesHindiForThemselvesOnlyAndKeepsItOnTheNextLogin() throws Exception {
        String tara = LoginHelper.bearerForTenantUser(mockMvc, "coolair", "tara@coolair.in", PASSWORD);
        String ravi = LoginHelper.bearerForTenantUser(mockMvc, "coolair", "ravi@coolair.in", PASSWORD);
        mockMvc.perform(get("/api/v1/auth/me").header("Authorization", tara)).andExpect(jsonPath("$.language").value("en"));

        mockMvc.perform(put("/api/v1/auth/me/language").header("Authorization", tara)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"language\":\"hi\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.language").value("hi"));

        mockMvc.perform(get("/api/v1/auth/me").header("Authorization", ravi)).andExpect(jsonPath("$.language").value("en"));
        mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"organizationCode\":\"coolair\",\"email\":\"tara@coolair.in\",\"password\":\"%s\"}".formatted(PASSWORD)))
                .andExpect(jsonPath("$.user.language").value("hi"));
    }

    @Test
    void onlyKnownLanguagesAndOnlyWhenSignedIn() throws Exception {
        String tara = LoginHelper.bearerForTenantUser(mockMvc, "coolair", "tara@coolair.in", PASSWORD);
        mockMvc.perform(put("/api/v1/auth/me/language").header("Authorization", tara)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"language\":\"fr\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/v1/auth/me/language").contentType(MediaType.APPLICATION_JSON).content("{\"language\":\"hi\"}"))
                .andExpect(status().isUnauthorized());
    }
}
