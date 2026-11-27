package com.opspilot.reporting;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;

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
import com.jayway.jsonpath.JsonPath;
import com.opspilot.TestcontainersConfiguration;
import com.opspilot.support.LoginHelper;
import com.opspilot.tenant.Tenant;
import com.opspilot.tenant.TenantRepository;
import com.opspilot.user.User;
import com.opspilot.user.UserRepository;
import com.opspilot.user.UserRole;

/** Milestone 36: CSV exports (D-077) and the organization profile printed on invoices (D-076). */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class ExportIntegrationTest {

    private static final String PASSWORD = "correct-horse-battery";

    @Autowired private MockMvc mockMvc;
    @Autowired private TenantRepository tenantRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JdbcTemplate jdbc;

    private String passwordHash;
    private String admin;
    private String manager;
    private String tech;
    private String liftCo;

    @BeforeEach
    void setUp() throws Exception {
        jdbc.execute("TRUNCATE email_outbox, notifications, invoice_payments, invoice_lines, invoices, stock_movements, "
                + "stock_levels, inventory_items, warehouses, work_order_assignments, work_orders, service_requests, "
                + "tenant_counters, assets, customer_users, customers, user_invitations, refresh_tokens, users, "
                + "tenants CASCADE");
        if (passwordHash == null) {
            passwordHash = passwordEncoder.encode(PASSWORD);
        }
        Tenant coolAir = tenantRepository.save(Tenant.register("coolair", "Cool Air", "Asia/Kolkata", null, null));
        Tenant lift = tenantRepository.save(Tenant.register("liftco", "Lift Co", "Asia/Kolkata", null, null));
        admin = user(coolAir, "asha@coolair.in", UserRole.ADMIN);
        manager = user(coolAir, "ravi@coolair.in", UserRole.MANAGER);
        tech = user(coolAir, "tara@coolair.in", UserRole.TECHNICIAN);
        liftCo = user(lift, "anu@liftco.in", UserRole.ADMIN);
    }

    @Test
    void customersCsvOpensInExcelAndCannotRunFormulas() throws Exception {
        customer(manager, "Café Mocha, Bandra", "29ABCDE1234F1Z5");
        customer(manager, "=HYPERLINK(\"http://evil\",\"click\")", null);
        customer(liftCo, "Lift Co secret customer", null);

        byte[] body = csv(manager, "customers").andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "text/csv;charset=UTF-8"))
                .andExpect(header().string("Content-Disposition",
                        org.hamcrest.Matchers.matchesPattern("attachment; filename=\"coolair-customers-\\d{4}-\\d{2}-\\d{2}\\.csv\"")))
                .andReturn().getResponse().getContentAsByteArray();
        String text = new String(body, StandardCharsets.UTF_8);
        assertThat(text).startsWith("﻿Name,Type,Status");
        assertThat(text).contains("\"Café Mocha, Bandra\",BUSINESS,ACTIVE").contains("29ABCDE1234F1Z5");
        // the formula is shown as text, quotes doubled
        assertThat(text).contains("\"'=HYPERLINK(\"\"http://evil\"\",\"\"click\"\")\"");
        assertThat(text).doesNotContain("Lift Co secret customer");
        assertThat(text.lines().count()).isEqualTo(3);
    }

    @Test
    void workOrdersAndStockExportOnlyThisOrganization() throws Exception {
        String taj = customer(manager, "Hotel Taj", null);
        send(manager, "/api/v1/work-orders", """
                {"customerId":"%s","title":"AC not cooling","description":"Lobby unit","priority":"HIGH"}""".formatted(taj))
                .andExpect(status().isCreated());
        String store = id(send(manager, "/api/v1/inventory/warehouses",
                "{\"code\":\"MAIN\",\"name\":\"Main store\",\"type\":\"WAREHOUSE\"}"));
        String item = id(send(manager, "/api/v1/inventory/items",
                "{\"sku\":\"FLT-200\",\"name\":\"Filter\",\"unit\":\"pcs\",\"unitPrice\":350,\"reorderLevel\":2}"));
        send(manager, "/api/v1/inventory/receipts",
                "{\"warehouseId\":\"%s\",\"itemId\":\"%s\",\"quantity\":5}".formatted(store, item));
        String liftCustomer = customer(liftCo, "Lift customer", null);
        send(liftCo, "/api/v1/work-orders", """
                {"customerId":"%s","title":"Lift job","description":"Check","priority":"LOW"}""".formatted(liftCustomer));

        String jobs = text(manager, "work-orders");
        assertThat(jobs).contains("WO-000001,AC not cooling,Hotel Taj,").doesNotContain("Lift job");
        assertThat(jobs.lines().count()).isEqualTo(2);
        assertThat(text(liftCo, "work-orders")).contains("Lift job").doesNotContain("AC not cooling");

        assertThat(text(manager, "stock")).contains("Main store,WAREHOUSE,FLT-200,Filter,pcs,5.000,2.000,350.00");
        assertThat(text(liftCo, "stock").lines().count()).isEqualTo(1); // header only
        assertThat(text(admin, "invoices").lines().count()).isEqualTo(1);
    }

    @Test
    void onlyTheOfficeCanExport() throws Exception {
        csv(tech, "customers").andExpect(status().isForbidden());
        csv(manager, "passwords").andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/exports/customers.csv")).andExpect(status().isUnauthorized());
    }

    @Test
    void adminEditsTheOrganizationProfileOthersOnlyRead() throws Exception {
        mockMvc.perform(get("/api/v1/organization").header("Authorization", tech))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("coolair"))
                .andExpect(jsonPath("$.taxId").doesNotExist());

        String update = """
                {"name":"Cool Air Services","contactEmail":"Office@CoolAir.in","contactPhone":"+91 98200 00000",
                 "address":"12 MG Road, Pune 411001","taxId":"27abcde1234f1z5","invoiceNote":"Bank: HDFC, A/c 123",
                 "version":0}""";
        mockMvc.perform(put("/api/v1/organization").header("Authorization", manager)
                .contentType(MediaType.APPLICATION_JSON).content(update)).andExpect(status().isForbidden());
        mockMvc.perform(put("/api/v1/organization").header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content(update))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Cool Air Services"))
                .andExpect(jsonPath("$.taxId").value("27ABCDE1234F1Z5"))
                .andExpect(jsonPath("$.contactEmail").value("office@coolair.in"))
                .andExpect(jsonPath("$.version").value(1));
        // stale version
        mockMvc.perform(put("/api/v1/organization").header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON).content(update)).andExpect(status().isConflict());
        // the other organization is untouched and reads only itself
        mockMvc.perform(get("/api/v1/organization").header("Authorization", liftCo))
                .andExpect(jsonPath("$.code").value("liftco"))
                .andExpect(jsonPath("$.name").value("Lift Co"))
                .andExpect(jsonPath("$.taxId").doesNotExist());
    }

    // ---------------- helpers ----------------

    private String user(Tenant t, String email, UserRole role) throws Exception {
        userRepository.save(User.createTenantUser(t.getId(), email, passwordHash, email.substring(0, email.indexOf('@')), role));
        return LoginHelper.bearerForTenantUser(mockMvc, t.getCode(), email, PASSWORD);
    }

    private String customer(String token, String name, String taxId) throws Exception {
        String body = "{\"type\":\"BUSINESS\",\"name\":%s,\"taxId\":%s}".formatted(
                quote(name),
                taxId == null ? "null" : quote(taxId));
        return id(send(token, "/api/v1/customers", body).andExpect(status().isCreated()));
    }

    private static String quote(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    private ResultActions send(String token, String path, String json) throws Exception {
        return mockMvc.perform(post(path).header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private static String id(ResultActions r) throws Exception {
        return JsonPath.read(r.andReturn().getResponse().getContentAsString(), "$.id");
    }

    private ResultActions csv(String token, String name) throws Exception {
        return mockMvc.perform(get("/api/v1/exports/" + name + ".csv").header("Authorization", token));
    }

    private String text(String token, String name) throws Exception {
        return new String(csv(token, name).andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsByteArray(), StandardCharsets.UTF_8);
    }
}
