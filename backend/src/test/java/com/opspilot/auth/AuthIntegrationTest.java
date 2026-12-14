package com.opspilot.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;


import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.access.hierarchicalroles.RoleHierarchy;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import com.jayway.jsonpath.JsonPath;
import com.opspilot.TestcontainersConfiguration;
import com.opspilot.tenant.Tenant;
import com.opspilot.tenant.TenantRepository;
import com.opspilot.user.User;
import com.opspilot.user.UserRepository;
import com.opspilot.user.UserRole;

/**
 * End-to-end tests of the auth API: real HTTP layer (MockMvc), real security filters, real PostgreSQL.
 * Every test starts from empty tables (see @BeforeEach) so tests can't influence each other.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class AuthIntegrationTest {

    private static final String PASSWORD = "correct-horse-battery";

    @Autowired private MockMvc mockMvc;
    @Autowired private TenantRepository tenantRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private RefreshTokenRepository refreshTokenRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtDecoder jwtDecoder;
    @Autowired private RoleHierarchy roleHierarchy;
    @Autowired private org.springframework.jdbc.core.JdbcTemplate jdbc;

    private Tenant coolAir;
    private User ravi;

    @BeforeEach
    void setUp() {
        jdbc.execute("TRUNCATE user_invitations, refresh_tokens, users, tenants, login_throttle CASCADE");

        coolAir = tenantRepository.save(Tenant.register("coolair", "Cool Air Services", "Asia/Kolkata", null, null));
        ravi = userRepository.save(User.createTenantUser(coolAir.getId(), "ravi@coolair.in",
                passwordEncoder.encode(PASSWORD), "Ravi Kumar", UserRole.MANAGER));
    }

    // ---------------- login ----------------

    @Test
    void tenantLoginReturnsAccessTokenAndSecureRefreshCookie() throws Exception {
        mockMvc.perform(login("coolair", "ravi@coolair.in", PASSWORD))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(900))
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.refreshToken").doesNotExist()) // never in JSON
                .andExpect(jsonPath("$.user.role").value("MANAGER"))
                .andExpect(jsonPath("$.user.tenant.code").value("coolair"))
                .andExpect(jsonPath("$.user.tenant.timeZone").value("Asia/Kolkata"))
                .andExpect(jsonPath("$.user.passwordHash").doesNotExist())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(header().string("Set-Cookie", org.hamcrest.Matchers.allOf(
                        org.hamcrest.Matchers.containsString("opspilot_refresh="),
                        org.hamcrest.Matchers.containsString("HttpOnly"),
                        org.hamcrest.Matchers.containsString("Secure"),
                        org.hamcrest.Matchers.containsString("SameSite=Strict"),
                        org.hamcrest.Matchers.containsString("Path=/api/v1/auth"))));

        assertThat(userRepository.findById(ravi.getId()).orElseThrow().getLastLoginAt()).isNotNull();
    }

    @Test
    void accessTokenCarriesUserTenantAndRoleClaims() throws Exception {
        Jwt jwt = jwtDecoder.decode(accessTokenOf(mockMvc.perform(login("coolair", "ravi@coolair.in", PASSWORD))
                .andReturn()));

        assertThat(jwt.getSubject()).isEqualTo(ravi.getId().toString());
        assertThat(jwt.getClaimAsString("tid")).isEqualTo(coolAir.getId().toString());
        assertThat(jwt.getClaimAsString("role")).isEqualTo("MANAGER");
        assertThat(jwt.getClaimAsString("iss")).isEqualTo("opspilot");
    }

    @Test
    void loginIsCaseInsensitiveForOrganizationCodeAndEmail() throws Exception {
        mockMvc.perform(login("CoolAir", "RAVI@coolair.IN", PASSWORD)).andExpect(status().isOk());
    }

    @Test
    void everyLoginFailureLooksIdenticalToPreventEnumeration() throws Exception {
        tenantRepository.save(suspended(Tenant.register("liftco", "Lift Co", "Asia/Kolkata", null, null)));
        User disabled = User.createTenantUser(coolAir.getId(), "old@coolair.in",
                passwordEncoder.encode(PASSWORD), "Old", UserRole.TECHNICIAN);
        disabled.disable();
        userRepository.save(disabled);

        String expected = AuthService.INVALID_CREDENTIALS;
        assertUnauthorized(login("coolair", "ravi@coolair.in", "wrong-password"), expected);   // wrong password
        assertUnauthorized(login("nosuchorg", "ravi@coolair.in", PASSWORD), expected);        // unknown org
        assertUnauthorized(login("coolair", "nobody@coolair.in", PASSWORD), expected);        // unknown email
        assertUnauthorized(login("coolair", "old@coolair.in", PASSWORD), expected);           // disabled user
        assertUnauthorized(login("liftco", "ravi@coolair.in", PASSWORD), expected);           // wrong/suspended org
    }

    @Test
    void userOfSuspendedOrganizationCannotLogIn() throws Exception {
        Tenant liftCo = tenantRepository.save(Tenant.register("liftco", "Lift Co", "Asia/Kolkata", null, null));
        userRepository.save(User.createTenantUser(liftCo.getId(), "anu@liftco.in",
                passwordEncoder.encode(PASSWORD), "Anu", UserRole.ADMIN));
        mockMvc.perform(login("liftco", "anu@liftco.in", PASSWORD)).andExpect(status().isOk());

        liftCo.suspend();
        tenantRepository.save(liftCo);

        assertUnauthorized(login("liftco", "anu@liftco.in", PASSWORD), AuthService.INVALID_CREDENTIALS);
    }

    @Test
    void missingFieldsAreRejectedWithValidationErrors() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors.length()").value(3));
    }

    // ---------------- platform login ----------------

    @Test
    void superAdminLogsInThroughPlatformEndpointOnly() throws Exception {
        userRepository.save(User.createSuperAdmin("root@opspilot.dev", passwordEncoder.encode(PASSWORD), "Root"));

        MvcResult result = mockMvc.perform(platformLogin("root@opspilot.dev", PASSWORD))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.role").value("SUPER_ADMIN"))
                .andExpect(jsonPath("$.user.tenant").doesNotExist())
                .andReturn();
        assertThat(jwtDecoder.decode(accessTokenOf(result)).hasClaim("tid")).isFalse();

        // a tenant user can't use the platform door
        mockMvc.perform(platformLogin("ravi@coolair.in", PASSWORD)).andExpect(status().isUnauthorized());
    }

    // ---------------- authorization ----------------

    @Test
    void meRequiresAValidBearerToken() throws Exception {
        String token = accessTokenOf(mockMvc.perform(login("coolair", "ravi@coolair.in", PASSWORD)).andReturn());

        mockMvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("ravi@coolair.in"))
                .andExpect(jsonPath("$.tenant.code").value("coolair"));

        mockMvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));

        String tampered = token.substring(0, token.length() - 4) + "AAAA"; // signature no longer matches
        mockMvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + tampered))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void tenantUserCannotEnterPlatformArea() throws Exception {
        String token = accessTokenOf(mockMvc.perform(login("coolair", "ravi@coolair.in", PASSWORD)).andReturn());

        mockMvc.perform(get("/api/v1/platform/tenants").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    }

    @Test
    void adminInheritsManagerPermissions() {
        assertThat(roleHierarchy.getReachableGrantedAuthorities(AuthorityUtils.createAuthorityList("ROLE_ADMIN")))
                .extracting(Object::toString)
                .contains("ROLE_ADMIN", "ROLE_MANAGER")
                .doesNotContain("ROLE_SUPER_ADMIN");
    }

    // ---------------- refresh + logout ----------------

    @Test
    void refreshRotatesTheTokenAndDetectsReuse() throws Exception {
        Cookie first = refreshCookieOf(mockMvc.perform(login("coolair", "ravi@coolair.in", PASSWORD)).andReturn());

        MvcResult refreshed = mockMvc.perform(post("/api/v1/auth/refresh").cookie(first))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andReturn();
        Cookie second = refreshCookieOf(refreshed);
        assertThat(second.getValue()).isNotEqualTo(first.getValue());

        // Attacker replays the OLD token -> rejected, and the whole family is revoked...
        mockMvc.perform(post("/api/v1/auth/refresh").cookie(first))
                .andExpect(status().isUnauthorized());
        // ...so even the legitimate newest token stops working.
        mockMvc.perform(post("/api/v1/auth/refresh").cookie(second))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void refreshFailsOnceUserIsDisabled() throws Exception {
        Cookie cookie = refreshCookieOf(mockMvc.perform(login("coolair", "ravi@coolair.in", PASSWORD)).andReturn());
        User user = userRepository.findById(ravi.getId()).orElseThrow();
        user.disable();
        userRepository.save(user);

        mockMvc.perform(post("/api/v1/auth/refresh").cookie(cookie)).andExpect(status().isUnauthorized());
    }

    @Test
    void refreshWithoutCookieIsUnauthorized() throws Exception {
        mockMvc.perform(post("/api/v1/auth/refresh"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void logoutRevokesSessionAndClearsCookie() throws Exception {
        Cookie cookie = refreshCookieOf(mockMvc.perform(login("coolair", "ravi@coolair.in", PASSWORD)).andReturn());

        mockMvc.perform(post("/api/v1/auth/logout").cookie(cookie))
                .andExpect(status().isNoContent())
                .andExpect(header().string("Set-Cookie", org.hamcrest.Matchers.containsString("Max-Age=0")));

        mockMvc.perform(post("/api/v1/auth/refresh").cookie(cookie)).andExpect(status().isUnauthorized());
    }

    @Test
    void refreshTokensAreStoredOnlyAsHashes() throws Exception {
        Cookie cookie = refreshCookieOf(mockMvc.perform(login("coolair", "ravi@coolair.in", PASSWORD)).andReturn());

        assertThat(refreshTokenRepository.findAll())
                .singleElement()
                .satisfies(token -> {
                    assertThat(token.getTokenHash()).hasSize(64).isNotEqualTo(cookie.getValue());
                    assertThat(token.getTokenHash()).isEqualTo(RefreshTokenService.hash(cookie.getValue()));
                });
    }

    // ---------------- helpers ----------------

    private static org.springframework.test.web.servlet.RequestBuilder login(String org, String email, String password) {
        return post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"organizationCode":"%s","email":"%s","password":"%s"}""".formatted(org, email, password));
    }

    private static org.springframework.test.web.servlet.RequestBuilder platformLogin(String email, String password) {
        return post("/api/v1/platform/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"email":"%s","password":"%s"}""".formatted(email, password));
    }

    private void assertUnauthorized(org.springframework.test.web.servlet.RequestBuilder request, String detail)
            throws Exception {
        mockMvc.perform(request)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
                .andExpect(jsonPath("$.detail").value(detail));
    }

    private static String accessTokenOf(MvcResult result) throws Exception {
        return JsonPath.read(result.getResponse().getContentAsString(), "$.accessToken");
    }

    private static Cookie refreshCookieOf(MvcResult result) {
        Cookie cookie = result.getResponse().getCookie(RefreshTokenCookies.NAME);
        assertThat(cookie).isNotNull();
        return cookie;
    }

    private static Tenant suspended(Tenant tenant) {
        tenant.suspend();
        return tenant;
    }

}
