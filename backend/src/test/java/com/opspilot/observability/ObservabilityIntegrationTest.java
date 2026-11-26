package com.opspilot.observability;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import com.opspilot.TestcontainersConfiguration;

/**
 * Metrics live on a separate management port (D-046). This test starts real servers on two random ports
 * and checks that Prometheus can scrape the management port while the public API port refuses the same path.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "management.server.port=0")
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class ObservabilityIntegrationTest {

    @LocalServerPort private int apiPort;
    @LocalManagementPort private int managementPort;

    private final HttpClient http = HttpClient.newHttpClient();

    @Test
    void prometheusIsServedOnTheManagementPortOnly() throws Exception {
        assertThat(managementPort).isNotEqualTo(apiPort);

        // one failed login so the business counter exists
        HttpResponse<String> login = post(apiPort, "/api/v1/auth/login",
                "{\"organizationCode\":\"nobody\",\"email\":\"x@y.in\",\"password\":\"wrong-password\"}");
        assertThat(login.statusCode()).isEqualTo(401);

        HttpResponse<String> scrape = get(managementPort, "/actuator/prometheus");
        assertThat(scrape.statusCode()).isEqualTo(200);
        assertThat(scrape.body())
                .contains("jvm_memory_used_bytes")
                .contains("http_server_requests_seconds")
                .contains("opspilot_logins_total{result=\"failure\"}");
        // no tenant ids or emails in metric labels (D-047)
        assertThat(scrape.body()).doesNotContain("x@y.in").doesNotContain("nobody");

        // same path on the public port: denied
        assertThat(get(apiPort, "/actuator/prometheus").statusCode()).isIn(401, 403);
        // the API port has no /actuator at all; the load balancer uses the probe paths instead
        assertThat(get(apiPort, "/readyz").statusCode()).isEqualTo(200);
        assertThat(get(apiPort, "/livez").statusCode()).isEqualTo(200);
        assertThat(get(managementPort, "/actuator/health").statusCode()).isEqualTo(200);
    }

    private HttpResponse<String> get(int port, String path) throws Exception {
        return http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET().build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(int port, String path, String json) throws Exception {
        return http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(json)).build(),
                HttpResponse.BodyHandlers.ofString());
    }
}
