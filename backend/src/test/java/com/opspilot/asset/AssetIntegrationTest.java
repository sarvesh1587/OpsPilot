package com.opspilot.asset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import com.jayway.jsonpath.JsonPath;
import com.opspilot.TestcontainersConfiguration;
import com.opspilot.support.LoginHelper;
import com.opspilot.tenant.Tenant;
import com.opspilot.tenant.TenantRepository;
import com.opspilot.user.User;
import com.opspilot.user.UserRepository;
import com.opspilot.user.UserRole;

/**
 * Assets. CoolAir has two customers (Hotel Taj, Sharma household); LiftCo has its own customer. Tests try every
 * way of reaching equipment that isn't yours: another organization's, another customer's, a body that points at a
 * foreign customer.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class AssetIntegrationTest {

    private static final String PASSWORD = "correct-horse-battery";

    @Autowired private MockMvc mockMvc;
    @Autowired private TenantRepository tenantRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JdbcTemplate jdbc;

    private String passwordHash;
    private Tenant coolAir;
    private String manager;       // CoolAir MANAGER
    private String liftCoAdmin;
    private String taj;           // CoolAir customers
    private String sharma;
    private String liftCoCustomer;

    @BeforeEach
    void setUp() throws Exception {
        jdbc.execute("TRUNCATE assets, customer_users, customers, user_invitations, refresh_tokens, users, tenants CASCADE");
        if (passwordHash == null) {
            passwordHash = passwordEncoder.encode(PASSWORD);
        }
        coolAir = tenantRepository.save(Tenant.register("coolair", "Cool Air", "Asia/Kolkata", null, null));
        Tenant liftCo = tenantRepository.save(Tenant.register("liftco", "Lift Co", "Asia/Kolkata", null, null));
        staff(coolAir, "ravi@coolair.in", UserRole.MANAGER);
        staff(coolAir, "tara@coolair.in", UserRole.TECHNICIAN);
        staff(liftCo, "anu@liftco.in", UserRole.ADMIN);
        manager = LoginHelper.bearerForTenantUser(mockMvc, "coolair", "ravi@coolair.in", PASSWORD);
        liftCoAdmin = LoginHelper.bearerForTenantUser(mockMvc, "liftco", "anu@liftco.in", PASSWORD);

        taj = createCustomer(manager, "Hotel Taj");
        sharma = createCustomer(manager, "Sharma household");
        liftCoCustomer = createCustomer(liftCoAdmin, "Tower One");
    }

    // ---------------- staff ----------------

    @Test
    void managerRegistersListsAndSearchesAssets() throws Exception {
        mockMvc.perform(post("/api/v1/assets").header("Authorization", manager)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(assetJson(taj, "Lobby AC 1", "SN-100", "2025-01-10", "2027-01-09")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.customer.id").value(taj))
                .andExpect(jsonPath("$.customer.name").value("Hotel Taj"))
                .andExpect(jsonPath("$.installedOn").value("2025-01-10"))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
        createAsset(taj, "Kitchen chiller", "SN-200");
        createAsset(sharma, "Bedroom split AC", null);

        mockMvc.perform(get("/api/v1/assets").header("Authorization", manager))
                .andExpect(jsonPath("$.page.totalElements").value(3))
                .andExpect(jsonPath("$.content[0].name").value("Bedroom split AC"))
                .andExpect(jsonPath("$.content[0].customer.name").value("Sharma household"));
        mockMvc.perform(get("/api/v1/assets").param("customerId", taj).header("Authorization", manager))
                .andExpect(jsonPath("$.content.length()").value(2));
        mockMvc.perform(get("/api/v1/assets").param("q", "sn-2").header("Authorization", manager))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].name").value("Kitchen chiller"));
        mockMvc.perform(get("/api/v1/assets").param("category", "hvac").header("Authorization", manager))
                .andExpect(jsonPath("$.content.length()").value(3));
        mockMvc.perform(get("/api/v1/assets").param("sort", "notes").header("Authorization", manager))
                .andExpect(status().isBadRequest());
    }

    @Test
    void serialNumberIsUniquePerOrganizationIgnoringCase() throws Exception {
        createAsset(taj, "Lobby AC 1", "SN-100");

        mockMvc.perform(post("/api/v1/assets").header("Authorization", manager).contentType(MediaType.APPLICATION_JSON)
                        .content(assetJson(sharma, "Copy", "sn-100", null, null)))
                .andExpect(status().isConflict());
        // another organization may register the same physical unit
        mockMvc.perform(post("/api/v1/assets").header("Authorization", liftCoAdmin).contentType(MediaType.APPLICATION_JSON)
                        .content(assetJson(liftCoCustomer, "Same unit", "SN-100", null, null)))
                .andExpect(status().isCreated());
    }

    @Test
    void invalidDatesAndMissingFieldsAreRejected() throws Exception {
        mockMvc.perform(post("/api/v1/assets").header("Authorization", manager).contentType(MediaType.APPLICATION_JSON)
                        .content(assetJson(taj, "AC", null, "2026-05-01", "2026-04-30")))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/v1/assets").header("Authorization", manager).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"AC\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void technicianCannotManageAssets() throws Exception {
        String technician = LoginHelper.bearerForTenantUser(mockMvc, "coolair", "tara@coolair.in", PASSWORD);
        mockMvc.perform(get("/api/v1/assets").header("Authorization", technician)).andExpect(status().isForbidden());
    }

    @Test
    void updateCanMoveAssetToAnotherCustomerWithOptimisticLocking() throws Exception {
        String ac = createAsset(taj, "Lobby AC 1", "SN-100");

        mockMvc.perform(put("/api/v1/assets/" + ac).header("Authorization", manager).contentType(MediaType.APPLICATION_JSON)
                        .content(updateJson(sharma, "Moved AC", "SN-100", 0)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.customer.name").value("Sharma household"))
                .andExpect(jsonPath("$.version").value(1));
        mockMvc.perform(put("/api/v1/assets/" + ac).header("Authorization", manager).contentType(MediaType.APPLICATION_JSON)
                        .content(updateJson(taj, "Stale", "SN-100", 0)))
                .andExpect(status().isConflict());
    }

    @Test
    void retiredAssetsStayButCanBeFiltered() throws Exception {
        String ac = createAsset(taj, "Old AC", "SN-1");
        createAsset(taj, "New AC", "SN-2");

        mockMvc.perform(post("/api/v1/assets/" + ac + "/retire").header("Authorization", manager)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"version\":0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RETIRED"));
        mockMvc.perform(post("/api/v1/assets/" + ac + "/retire").header("Authorization", manager)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"version\":1}"))
                .andExpect(status().isUnprocessableContent());
        mockMvc.perform(get("/api/v1/assets").param("status", "ACTIVE").header("Authorization", manager))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].name").value("New AC"));
        mockMvc.perform(post("/api/v1/assets/" + ac + "/reactivate").header("Authorization", manager)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"version\":1}"))
                .andExpect(status().isOk());
    }

    @Test
    void cannotAddAssetsToInactiveCustomer() throws Exception {
        mockMvc.perform(post("/api/v1/customers/" + sharma + "/deactivate").header("Authorization", manager)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"version\":0}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/assets").header("Authorization", manager).contentType(MediaType.APPLICATION_JSON)
                        .content(assetJson(sharma, "AC", null, null, null)))
                .andExpect(status().isUnprocessableContent());
    }

    // ---------------- cross-tenant ----------------

    @Test
    void cannotRegisterAssetForAnotherOrganizationsCustomer() throws Exception {
        mockMvc.perform(post("/api/v1/assets").header("Authorization", manager).contentType(MediaType.APPLICATION_JSON)
                        .content(assetJson(liftCoCustomer, "Sneaky", null, null, null)))
                .andExpect(status().isNotFound());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM assets", Integer.class)).isZero();
    }

    @Test
    void anotherOrganizationsAssetIsInvisibleAndUntouchable() throws Exception {
        String ac = createAsset(taj, "Lobby AC 1", "SN-100");

        mockMvc.perform(get("/api/v1/assets").header("Authorization", liftCoAdmin))
                .andExpect(jsonPath("$.page.totalElements").value(0));
        mockMvc.perform(get("/api/v1/assets").param("customerId", taj).header("Authorization", liftCoAdmin))
                .andExpect(jsonPath("$.page.totalElements").value(0));
        mockMvc.perform(get("/api/v1/assets/" + ac).header("Authorization", liftCoAdmin))
                .andExpect(status().isNotFound());
        mockMvc.perform(put("/api/v1/assets/" + ac).header("Authorization", liftCoAdmin).contentType(MediaType.APPLICATION_JSON)
                        .content(updateJson(liftCoCustomer, "Stolen", "SN-100", 0)))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/assets/" + ac + "/retire").header("Authorization", liftCoAdmin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"version\":0}"))
                .andExpect(status().isNotFound());

        assertThat(jdbc.queryForObject("SELECT name || '/' || status || '/' || customer_id FROM assets WHERE id = ?::uuid",
                String.class, ac)).isEqualTo("Lobby AC 1/ACTIVE/" + taj);
    }

    /** Moving an asset to a foreign customer through PUT must fail too (body points across organizations). */
    @Test
    void cannotMoveAssetToAnotherOrganizationsCustomer() throws Exception {
        String ac = createAsset(taj, "Lobby AC 1", "SN-100");
        mockMvc.perform(put("/api/v1/assets/" + ac).header("Authorization", manager).contentType(MediaType.APPLICATION_JSON)
                        .content(updateJson(liftCoCustomer, "Lobby AC 1", "SN-100", 0)))
                .andExpect(status().isNotFound());
    }

    @Test
    void databaseRejectsAssetPointingAtCustomerOfAnotherOrganization() {
        assertThatThrownBy(() -> jdbc.update("""
                        INSERT INTO assets (id, tenant_id, customer_id, name, category, created_at, updated_at)
                        VALUES (gen_random_uuid(), ?, ?::uuid, 'x', 'HVAC', ?, ?)""",
                coolAir.getId(), liftCoCustomer, Timestamp.from(Instant.now()), Timestamp.from(Instant.now())))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("fk_assets_customer");
    }

    // ---------------- customer portal ----------------

    @Test
    void customerSeesOnlyTheirOwnEquipment() throws Exception {
        String tajAc = createAsset(taj, "Lobby AC 1", "SN-100");
        String sharmaAc = createAsset(sharma, "Bedroom split AC", null);
        String gm = customerLogin(taj, "gm@hoteltaj.in");

        mockMvc.perform(get("/api/v1/portal/assets").header("Authorization", gm))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(tajAc))
                .andExpect(jsonPath("$[0].notes").doesNotExist());
        mockMvc.perform(get("/api/v1/portal/assets/" + tajAc).header("Authorization", gm))
                .andExpect(status().isOk());
        // same organization, different customer -> 404
        mockMvc.perform(get("/api/v1/portal/assets/" + sharmaAc).header("Authorization", gm))
                .andExpect(status().isNotFound());
        // customers can't use the staff API, staff have no portal
        mockMvc.perform(get("/api/v1/assets/" + tajAc).header("Authorization", gm)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/portal/assets").header("Authorization", manager)).andExpect(status().isForbidden());
    }

    // ---------------- helpers ----------------

    private void staff(Tenant tenant, String email, UserRole role) {
        userRepository.save(User.createTenantUser(tenant.getId(), email, passwordHash,
                email.substring(0, email.indexOf('@')), role));
    }

    private String createCustomer(String token, String name) throws Exception {
        String body = mockMvc.perform(post("/api/v1/customers").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"BUSINESS\",\"name\":\"%s\"}".formatted(name)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    private String createAsset(String customerId, String name, String serial) throws Exception {
        String body = mockMvc.perform(post("/api/v1/assets").header("Authorization", manager)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(assetJson(customerId, name, serial, null, null)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    private String customerLogin(String customerId, String email) throws Exception {
        String body = mockMvc.perform(post("/api/v1/customers/" + customerId + "/logins").header("Authorization", manager)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"GM\",\"email\":\"%s\"}".formatted(email)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String url = JsonPath.read(body, "$.invitation.setupUrl");
        String token = url.substring(url.indexOf("#token=") + "#token=".length());
        mockMvc.perform(post("/api/v1/invitations/accept").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"%s\",\"password\":\"%s\"}".formatted(token, PASSWORD)))
                .andExpect(status().isNoContent());
        return LoginHelper.bearerForTenantUser(mockMvc, "coolair", email, PASSWORD);
    }

    private static String assetJson(String customerId, String name, String serial, String installedOn,
                                    String warrantyExpiresOn) {
        return """
                {"customerId":"%s","name":"%s","category":"HVAC","manufacturer":"Daikin","model":"FTKF50",
                 "serialNumber":%s,"installedOn":%s,"warrantyExpiresOn":%s,"location":"Ground floor","notes":"Internal"}"""
                .formatted(customerId, name, quote(serial), quote(installedOn), quote(warrantyExpiresOn));
    }

    private static String updateJson(String customerId, String name, String serial, long version) {
        return """
                {"customerId":"%s","name":"%s","category":"HVAC","serialNumber":%s,"version":%d}"""
                .formatted(customerId, name, quote(serial), version);
    }

    private static String quote(String value) {
        return value == null ? "null" : "\"" + value + "\"";
    }
}
