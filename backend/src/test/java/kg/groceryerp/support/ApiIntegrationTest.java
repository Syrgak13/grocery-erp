package kg.groceryerp.support;

import kg.groceryerp.integration.PostgresIntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

/**
 * Основа интеграционных тестов API: настоящий сервер на случайном порту, PostgreSQL 16 и часы,
 * которые можно сдвинуть. Все наследники используют один контекст Spring.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestClockConfig.class)
public abstract class ApiIntegrationTest extends PostgresIntegrationTest {

    @LocalServerPort
    protected int port;

    @Autowired
    protected MutableClock clock;

    protected ApiClient api;

    @BeforeEach
    void setUpApi() {
        api = new ApiClient(port);
        clock.reset();
    }

    @AfterEach
    void resetClock() {
        clock.reset();
    }
}
