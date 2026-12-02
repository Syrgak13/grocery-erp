package kg.groceryerp.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

/**
 * S0-AC-04, S0-AC-06, S0-AC-07: API закрыт по умолчанию, ошибки в формате RFC 9457,
 * каждый ответ несёт X-Request-Id, OpenAPI вне профиля dev не публикуется.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SecurityBaselineIT extends PostgresIntegrationTest {

    private final HttpClient http = HttpClient.newHttpClient();

    @LocalServerPort
    int port;

    @Test
    void apiWithoutTokenReturns401Problem() throws Exception {
        HttpResponse<String> response = send(request("/api/v1/products").GET().build());

        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(response.headers().firstValue("Content-Type")).hasValueSatisfying(
                type -> assertThat(type).startsWith("application/problem+json"));
        assertThat(response.body())
                .contains("\"code\":\"UNAUTHENTICATED\"")
                .contains("\"status\":401")
                .contains("\"type\":\"/problems/unauthenticated\"")
                .contains("\"requestId\":\"" + response.headers().firstValue("X-Request-Id").orElseThrow() + "\"");
    }

    @Test
    void postWithoutTokenIsUnauthenticatedNotCsrfForbidden() throws Exception {
        HttpResponse<String> response = send(request("/api/v1/sales")
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{}"))
                .build());

        assertThat(response.statusCode()).isEqualTo(401);
    }

    @Test
    void everyResponseHasGeneratedRequestId() throws Exception {
        HttpResponse<String> response = send(request("/actuator/health").GET().build());

        String requestId = response.headers().firstValue("X-Request-Id").orElseThrow();
        assertThat(UUID.fromString(requestId)).isNotNull();
    }

    @Test
    void validIncomingRequestIdIsKept() throws Exception {
        String incoming = UUID.randomUUID().toString();
        HttpResponse<String> response = send(request("/actuator/health").header("X-Request-Id", incoming).GET().build());

        assertThat(response.headers().firstValue("X-Request-Id")).hasValue(incoming);
    }

    @Test
    void forgedIncomingRequestIdIsReplaced() throws Exception {
        String forged = "abc\\n2026-01-01 ERROR fake log line";
        HttpResponse<String> response = send(request("/actuator/health").header("X-Request-Id", forged).GET().build());

        String requestId = response.headers().firstValue("X-Request-Id").orElseThrow();
        assertThat(requestId).isNotEqualTo(forged);
        assertThat(UUID.fromString(requestId)).isNotNull();
    }

    @Test
    void openApiIsNotPublishedOutsideDevProfile() throws Exception {
        assertThat(send(request("/v3/api-docs").GET().build()).statusCode()).isNotEqualTo(200);
        assertThat(send(request("/swagger-ui.html").GET().build()).statusCode()).isNotEqualTo(200);
    }

    @Test
    void otherActuatorEndpointsAreNotExposed() throws Exception {
        assertThat(send(request("/actuator/env").GET().build()).statusCode()).isIn(401, 404);
        assertThat(send(request("/actuator/beans").GET().build()).statusCode()).isIn(401, 404);
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
    }

    private HttpResponse<String> send(HttpRequest request) throws Exception {
        return http.send(request, HttpResponse.BodyHandlers.ofString());
    }
}
