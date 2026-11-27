package com.opspilot.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import com.opspilot.TestcontainersConfiguration;

/** D-074 per-IP limit (switched on here with a tiny limit) and D-073 signup switched off. */
@SpringBootTest(properties = {"opspilot.rate-limit.enabled=true", "opspilot.rate-limit.auth-per-minute=3",
        "opspilot.rate-limit.api-per-minute=1000", "opspilot.signup.enabled=false"})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class RateLimitAndSignupOffIntegrationTest {

    @Autowired private MockMvc mockMvc;

    private static RequestPostProcessor from(String ip) {
        return request -> {
            request.setRemoteAddr(ip);
            return request;
        };
    }

    @Test
    void oneAddressHittingLoginTooOftenGets429WithRetryAfterOthersDoNot() throws Exception {
        MockHttpServletResponse limited = null;
        // the window is one wall-clock minute, so allow for crossing a minute boundary once
        for (int i = 0; i < 8 && limited == null; i++) {
            MockHttpServletResponse r = mockMvc.perform(post("/api/v1/auth/password-reset").with(from("203.0.113.7"))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"organizationCode\":\"nope\",\"email\":\"a@b.in\"}")).andReturn().getResponse();
            if (r.getStatus() == 429) {
                limited = r;
            } else {
                assertThat(r.getStatus()).isEqualTo(202);
            }
        }
        assertThat(limited).as("a 429 after 3 requests a minute").isNotNull();
        assertThat(limited.getHeader("Retry-After")).isNotBlank();
        assertThat(limited.getContentAsString()).contains("TOO_MANY_REQUESTS");

        // another address is unaffected, and so are normal API calls from the limited one
        mockMvc.perform(post("/api/v1/auth/password-reset").with(from("198.51.100.4"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"organizationCode\":\"nope\",\"email\":\"a@b.in\"}")).andExpect(status().isAccepted());
        mockMvc.perform(get("/api/v1/auth/me").with(from("203.0.113.7"))).andExpect(status().isUnauthorized());
    }

    @Test
    void signupCanBeSwitchedOff() throws Exception {
        mockMvc.perform(get("/api/v1/signup/code-available").param("code", "fresh-co").with(from("192.0.2.50")))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/signup").with(from("192.0.2.51")).contentType(MediaType.APPLICATION_JSON).content("""
                {"organizationName":"Fresh","code":"fresh-co","timeZone":"Asia/Kolkata","fullName":"F","email":"f@f.in"}"""))
                .andExpect(status().isNotFound());
    }
}
