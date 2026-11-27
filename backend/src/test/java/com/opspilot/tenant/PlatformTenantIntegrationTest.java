package com.opspilot.tenant;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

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
import com.opspilot.user.User;
import com.opspilot.user.UserRepository;
import com.opspilot.user.UserRole;

/** SUPER_ADMIN tenant management: list, get, activate/suspend, and who may NOT use it. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class PlatformTenantIntegrationTest {

    private static final String PASSWORD = "correct-horse-battery";

    @Autowired private MockMvc mockMvc;
    @Autowired private TenantRepository tenantRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JdbcTemplate jdbc;

    private String superAdmin;
    private Tenant coolAir;
    private Tenant liftCo;

    @BeforeEach
    void setUp() throws Exception {
        // TRUNCATE ... CASCADE empties every identity table regardless of foreign keys
        jdbc.execute("TRUNCATE user_invitations, refresh_tokens, users, tenants CASCADE");

        userRepository.save(User.createSuperAdmin("root@opspilot.dev", passwordEncoder.encode(PASSWORD), "Root"));
        coolAir = tenantRepository.save(Tenant.register("coolair", "Cool Air Services", "Asia/Kolkata", null, null));
        liftCo = tenantRepository.save(Tenant.register("liftco", "Lift Co", "Asia/Kolkata", null, null));
        userRepository.save(User.createTenantUser(coolAir.getId(), "priya@coolair.in",
                passwordEncoder.encode(PASSWORD), "Priya", UserRole.ADMIN));

        superAdmin = LoginHelper.bearerForSuperAdmin(mockMvc, "root@opspilot.dev", PASSWORD);
    }

    @Test
    void superAdminListsTenantsNewestFirstWithPageMetadata() throws Exception {
        mockMvc.perform(get("/api/v1/platform/tenants").header("Authorization", superAdmin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].code").value("liftco")) // registered after coolair
                .andExpect(jsonPath("$.content[1].code").value("coolair"))
                .andExpect(jsonPath("$.page.totalElements").value(2))
                .andExpect(jsonPath("$.page.size").value(20));
    }

    @Test
    void listCanFilterByStatusAndPaginate() throws Exception {
        liftCo.suspend();
        tenantRepository.save(liftCo);

        mockMvc.perform(get("/api/v1/platform/tenants?status=SUSPENDED").header("Authorization", superAdmin))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].code").value("liftco"));

        mockMvc.perform(get("/api/v1/platform/tenants?size=1&page=1&sort=code,asc").header("Authorization", superAdmin))
                .andExpect(jsonPath("$.content[0].code").value("liftco"))
                .andExpect(jsonPath("$.page.totalPages").value(2));
    }

    @Test
    void sortingByUnknownOrPrivateFieldIsRejected() throws Exception {
        mockMvc.perform(get("/api/v1/platform/tenants?sort=version").header("Authorization", superAdmin))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void pageSizeIsCappedAt100() throws Exception {
        mockMvc.perform(get("/api/v1/platform/tenants?size=5000").header("Authorization", superAdmin))
                .andExpect(jsonPath("$.page.size").value(100));
    }

    @Test
    void getReturnsTenantOr404() throws Exception {
        mockMvc.perform(get("/api/v1/platform/tenants/" + coolAir.getId()).header("Authorization", superAdmin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Cool Air Services"))
                .andExpect(jsonPath("$.version").value(0));

        mockMvc.perform(get("/api/v1/platform/tenants/" + UUID.randomUUID()).header("Authorization", superAdmin))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }

    @Test
    void suspendingBlocksLoginAndActivatingRestoresIt() throws Exception {
        mockMvc.perform(statusChange(coolAir.getId(), "SUSPENDED", 0))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUSPENDED"))
                .andExpect(jsonPath("$.version").value(1));

        mockMvc.perform(tenantLogin()).andExpect(status().isUnauthorized());

        mockMvc.perform(statusChange(coolAir.getId(), "ACTIVE", 1)).andExpect(status().isOk());
        mockMvc.perform(tenantLogin()).andExpect(status().isOk());
    }

    @Test
    void staleVersionIsRejectedWith409() throws Exception {
        mockMvc.perform(statusChange(coolAir.getId(), "SUSPENDED", 0)).andExpect(status().isOk());

        // a second admin still holds version 0
        mockMvc.perform(statusChange(coolAir.getId(), "ACTIVE", 0))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
    }

    @Test
    void invalidStatusValueIsA400() throws Exception {
        mockMvc.perform(patch("/api/v1/platform/tenants/" + coolAir.getId() + "/status")
                        .header("Authorization", superAdmin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DELETED\",\"version\":0}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void tenantAdminCannotUsePlatformEndpoints() throws Exception {
        String tenantAdmin = LoginHelper.bearerForTenantUser(mockMvc, "coolair", "priya@coolair.in", PASSWORD);

        mockMvc.perform(get("/api/v1/platform/tenants").header("Authorization", tenantAdmin))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch("/api/v1/platform/tenants/" + liftCo.getId() + "/status")
                        .header("Authorization", tenantAdmin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"SUSPENDED\",\"version\":0}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void anonymousCallerGets401() throws Exception {
        mockMvc.perform(get("/api/v1/platform/tenants")).andExpect(status().isUnauthorized());
    }

    private org.springframework.test.web.servlet.RequestBuilder statusChange(UUID id, String status, long version) {
        return patch("/api/v1/platform/tenants/" + id + "/status")
                .header("Authorization", superAdmin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"%s\",\"version\":%d}".formatted(status, version));
    }

    private org.springframework.test.web.servlet.RequestBuilder tenantLogin() {
        return post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"organizationCode\":\"coolair\",\"email\":\"priya@coolair.in\",\"password\":\"%s\"}"
                        .formatted(PASSWORD));
    }
}
