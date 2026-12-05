package kg.groceryerp.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

/** S0-AC-02, S0-AC-03: приложение стартует на PostgreSQL 16, миграции применены, health = UP. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ApplicationStartupIT extends PostgresIntegrationTest {

    private final HttpClient http = HttpClient.newHttpClient();

    @LocalServerPort
    int port;

    @Autowired
    Flyway flyway;

    @Test
    void migrationsAreAppliedToEmptyDatabase() {
        var applied = flyway.info().applied();
        assertThat(applied).extracting(info -> info.getScript())
                .contains("V001__baseline.sql", "V002__stores_users_auth.sql", "V003__catalog.sql",
                        "V004__suppliers_purchases_inventory.sql",
                        "V005__write_offs_counts_reconciliation.sql", "V006__sales.sql",
                        "V007__expenses_reports.sql", "V008__customer_returns.sql", "V009__expiration.sql", "V010__replenishment_orders.sql",
                        "V011__payments_recurring_expenses.sql",
                        "R__grants.sql");
        assertThat(flyway.info().pending()).isEmpty();
    }

    @Test
    void readinessIncludesDatabaseAndIsUp() throws Exception {
        HttpResponse<String> response = get("/actuator/health/readiness");
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("\"status\":\"UP\"");
    }

    @Test
    void livenessIsUp() throws Exception {
        HttpResponse<String> response = get("/actuator/health/liveness");
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("\"status\":\"UP\"");
    }

    @Test
    void healthDoesNotExposeDetails() throws Exception {
        HttpResponse<String> response = get("/actuator/health");
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).doesNotContain("postgres", "jdbc", "diskSpace");
    }

    private HttpResponse<String> get(String path) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET().build();
        return http.send(request, HttpResponse.BodyHandlers.ofString());
    }
}
