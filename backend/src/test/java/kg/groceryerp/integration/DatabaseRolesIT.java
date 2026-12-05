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
    void FR_029_appRoleCannotRewritePriceHistory() {
        assertThatThrownBy(() -> jdbc.update("update product_price_history set new_price = 1"))
                .rootCause().hasMessageContaining("permission denied");
        assertThatThrownBy(() -> jdbc.update("delete from product_price_history"))
                .rootCause().hasMessageContaining("permission denied");
    }

    @Test
    void AC_AUD_02_appRoleCannotUpdateOrDeleteAuditLog() {
        jdbc.update("insert into audit_log (event_type, created_at) values ('ROLES_PROBE', now())");
        assertThat(jdbc.queryForObject("select count(*) from audit_log where event_type = 'ROLES_PROBE'", Long.class))
                .isPositive();
        assertThatThrownBy(() -> jdbc.update("update audit_log set event_type = 'TAMPERED' where event_type = 'ROLES_PROBE'"))
                .rootCause().hasMessageContaining("permission denied");
        assertThatThrownBy(() -> jdbc.update("delete from audit_log where event_type = 'ROLES_PROBE'"))
                .rootCause().hasMessageContaining("permission denied");
        assertThatThrownBy(() -> jdbc.execute("truncate audit_log"))
                .rootCause().hasMessageContaining("permission denied");
    }

    @Test
    void FR_071_movementsAndIdempotencyKeysAreAppendOnly() {
        for (String table : new String[] {"stock_movement", "idempotency_key"}) {
            assertThatThrownBy(() -> jdbc.update("update " + table + " set created_at = now()"))
                    .as(table).rootCause().hasMessageContaining("permission denied");
            assertThatThrownBy(() -> jdbc.update("delete from " + table))
                    .as(table).rootCause().hasMessageContaining("permission denied");
            assertThatThrownBy(() -> jdbc.execute("truncate " + table))
                    .as(table).rootCause().hasMessageContaining("permission denied");
        }
    }

    @Test
    void appRoleHasDmlOnSprintOneTables() {
        for (String table : new String[] {"store", "store_settings", "app_user", "user_permission", "refresh_token"}) {
            assertThat(jdbc.queryForObject("select has_table_privilege(current_user, ?, 'UPDATE')", Boolean.class, table))
                    .as(table).isTrue();
        }
    }

    /** NFR-070: pg_dump под grocery_backup читает все таблицы и состояние всех последовательностей (D-064). */
    @Test
    void NFR_070_backupRoleCanReadEveryTableAndSequence() {
        assertThat(jdbc.queryForList("""
                select c.relname from pg_class c join pg_namespace n on n.oid = c.relnamespace
                 where n.nspname = 'public' and c.relkind in ('r', 'S')
                   and not has_table_privilege('grocery_backup', c.oid, 'SELECT')
                """, String.class)).isEmpty();
        assertThat(jdbc.queryForObject("select has_table_privilege('grocery_backup', 'audit_log', 'INSERT')",
                Boolean.class)).isFalse();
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
