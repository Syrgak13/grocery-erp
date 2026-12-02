package kg.groceryerp.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * S0-AC-02: приложение подключено как grocery_app и не может менять схему (DATABASE.md §6, AC-AUD-02).
 * Таблицы, созданные владельцем в будущих миграциях, автоматически доступны приложению для DML.
 */
@SpringBootTest
class DatabaseRolesIT extends PostgresIntegrationTest {

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void applicationConnectsAsAppRole() {
        assertThat(jdbc.queryForObject("select current_user", String.class)).isEqualTo(APP_USER);
    }

    @Test
    void appRoleIsNotSuperuserAndCannotCreateTables() {
        assertThat(jdbc.queryForObject("select rolsuper from pg_roles where rolname = current_user", Boolean.class))
                .isFalse();
        assertThatThrownBy(() -> jdbc.execute("create table hacker_table (id int)"))
                .rootCause().hasMessageContaining("permission denied");
    }

    @Test
    void appRoleCannotReadFlywayHistory() {
        assertThatThrownBy(() -> jdbc.queryForObject("select count(*) from flyway_schema_history", Long.class))
                .rootCause().hasMessageContaining("permission denied");
    }

    @Test
    void trigramExtensionIsInstalled() {
        assertThat(jdbc.queryForObject("select count(*) from pg_extension where extname = 'pg_trgm'", Long.class))
                .isEqualTo(1L);
    }

    @Test
    void tablesCreatedByOwnerGetDmlGrantsForApp() throws SQLException {
        try (Connection owner = DriverManager.getConnection(POSTGRES.getJdbcUrl(), OWNER_USER, OWNER_PASSWORD)) {
            owner.createStatement().execute("create table roles_probe (id bigint generated always as identity, note text)");
            try {
                jdbc.update("insert into roles_probe (note) values ('ok')");
                assertThat(jdbc.queryForObject("select count(*) from roles_probe", Long.class)).isEqualTo(1L);
                assertThatThrownBy(() -> jdbc.execute("drop table roles_probe"))
                        .rootCause().hasMessageContaining("must be owner");
            } finally {
                owner.createStatement().execute("drop table roles_probe");
            }
        }
    }
}
