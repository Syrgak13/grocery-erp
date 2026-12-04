package kg.groceryerp.shared.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;

import java.util.List;
import java.util.Map;
import kg.groceryerp.shared.audit.AuditEventTypes;
import kg.groceryerp.shared.audit.AuditLog;
import kg.groceryerp.support.ApiClient;
import kg.groceryerp.support.ApiIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/** SECURITY §8.4, AC-AUD-05 (механизм): сбой записи аудита откатывает действие целиком. */
class AuditTransactionIT extends ApiIntegrationTest {

    @MockitoSpyBean
    AuditLog audit;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void failedAuditWriteRollsBackPermissionChange() {
        var owner = api.registerStore(ApiClient.uniqueLogin("audit.tx"));
        var staff = api.createActiveStaff(owner, ApiClient.uniqueLogin("audit.staff"));
        doThrow(new IllegalStateException("audit storage unavailable")).when(audit)
                .record(argThat(event -> event != null && AuditEventTypes.PERMISSION_CHANGED.equals(event.eventType())));

        var response = api.put("/api/v1/users/" + staff.userId() + "/permissions", owner.accessToken(),
                Map.of("permissions", List.of("stock.writeoff")));

        assertThat(response.status()).isEqualTo(500);
        assertThat(response.code()).isEqualTo("INTERNAL_ERROR");
        assertThat(jdbc.queryForObject("select count(*) from user_permission where user_id = ?", Long.class,
                staff.userId())).isZero();
    }
}
