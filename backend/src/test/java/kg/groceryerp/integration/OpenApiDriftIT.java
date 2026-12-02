package kg.groceryerp.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * S0-AC-07, NFR-052: закоммиченная спецификация {@code docs/api/openapi.json} совпадает с тем,
 * что генерирует приложение. Обновить файл: {@code ./mvnw verify -Dopenapi.update=true}.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "springdoc.api-docs.enabled=true")
class OpenApiDriftIT extends PostgresIntegrationTest {

    private static final Path SPEC = Path.of("../docs/api/openapi.json");

    private final JsonMapper json = JsonMapper.builder()
            .enable(SerializationFeature.INDENT_OUTPUT)
            .build();

    @LocalServerPort
    int port;

    @Test
    void committedSpecificationMatchesGenerated() throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/v3/api-docs")).GET().build();
        HttpResponse<String> response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200);

        JsonNode generated = json.readTree(response.body());
        String pretty = json.writeValueAsString(generated) + "\n";

        if (Boolean.getBoolean("openapi.update")) {
            Files.createDirectories(SPEC.getParent());
            Files.writeString(SPEC, pretty);
        }

        assertThat(SPEC).as("docs/api/openapi.json отсутствует: ./mvnw verify -Dopenapi.update=true").exists();
        JsonNode committed = json.readTree(Files.readString(SPEC));
        assertThat(committed)
                .as("Спецификация API изменилась. Обновите её: ./mvnw verify -Dopenapi.update=true")
                .isEqualTo(generated);
    }
}
