package kg.groceryerp.integration;

import java.nio.file.Path;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

/**
 * Основа интеграционных тестов: настоящий PostgreSQL 16 в Testcontainers (CLAUDE.md, «Тесты»).
 * Роли создаёт тот же скрипт, что и в Docker Compose ({@code infra/postgres/init/01-roles.sh}),
 * поэтому тесты проверяют и его. Контейнер общий для всех тестов JVM.
 */
public abstract class PostgresIntegrationTest {

    protected static final String OWNER_USER = "grocery_owner";
    protected static final String OWNER_PASSWORD = "owner-test-password";
    protected static final String APP_USER = "grocery_app";
    protected static final String APP_PASSWORD = "app-test-password";
    /** Ключ JWT только для тестов: 32 байта открытого текста в base64 (не секрет, поэтому не литерал base64). */
    protected static final String TEST_JWT_SECRET = java.util.Base64.getEncoder()
            .encodeToString("test-only-jwt-key-not-a-secret!!".getBytes(java.nio.charset.StandardCharsets.US_ASCII));

    protected static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16.16")
            .withDatabaseName("grocery")
            .withUsername("postgres")
            .withPassword("admin-test-password")
            .withEnv("DB_OWNER_PASSWORD", OWNER_PASSWORD)
            .withEnv("DB_APP_PASSWORD", APP_PASSWORD)
            .withEnv("DB_BACKUP_PASSWORD", "backup-test-password")
            .withCopyFileToContainer(
                    MountableFile.forHostPath(Path.of("../infra/postgres/init/01-roles.sh"), 0755),
                    "/docker-entrypoint-initdb.d/01-roles.sh");

    static {
        POSTGRES.start();
    }

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", () -> APP_USER);
        registry.add("spring.datasource.password", () -> APP_PASSWORD);
        registry.add("spring.flyway.user", () -> OWNER_USER);
        registry.add("spring.flyway.password", () -> OWNER_PASSWORD);
        // Тестовый ключ JWT (не секрет: только для тестов) и лимит входа, не мешающий сотням входов в тестах
        registry.add("grocery.security.jwt.current-secret", () -> TEST_JWT_SECRET);
        registry.add("grocery.security.login.rate-limit-per-minute", () -> "100000");
    }
}
