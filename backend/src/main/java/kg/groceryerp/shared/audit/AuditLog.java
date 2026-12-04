package kg.groceryerp.shared.audit;

import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;
import kg.groceryerp.shared.time.BusinessClock;
import kg.groceryerp.shared.web.ClientRequestInfo;
import kg.groceryerp.shared.web.RequestIds;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Запись в журнал аудита (FR-211, SEC-009). Вызывается внутри транзакции действия: если запись
 * не удалась, действие откатывается (SECURITY §8.4, AC-AUD-05). У роли БД приложения нет прав
 * UPDATE и DELETE на таблицу (AC-AUD-02), поэтому методов изменения здесь нет и быть не может.
 */
@Component
public class AuditLog {

    private final JdbcClient jdbc;
    private final JsonMapper json;
    private final BusinessClock clock;

    public AuditLog(JdbcClient jdbc, JsonMapper json, BusinessClock clock) {
        this.jdbc = jdbc;
        this.json = json;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void record(AuditEvent event) {
        jdbc.sql("""
                        INSERT INTO audit_log (store_id, user_id, event_type, entity_type, entity_id,
                                               old_value, new_value, ip, request_id, created_at)
                        VALUES (:storeId, :userId, :eventType, :entityType, :entityId,
                                CAST(:oldValue AS jsonb), CAST(:newValue AS jsonb), CAST(:ip AS inet),
                                CAST(:requestId AS uuid), :createdAt)
                        """)
                .param("storeId", event.storeId())
                .param("userId", event.userId())
                .param("eventType", event.eventType())
                .param("entityType", event.entityType())
                .param("entityId", event.entityId())
                .param("oldValue", toJson(event.oldValue()))
                .param("newValue", toJson(event.newValue()))
                .param("ip", ClientRequestInfo.ip())
                .param("requestId", requestId())
                .param("createdAt", clock.now().atOffset(ZoneOffset.UTC))
                .update();
    }

    private String toJson(Map<String, Object> value) {
        return value == null ? null : json.writeValueAsString(value);
    }

    private static String requestId() {
        String current = RequestIds.current();
        if (current == null) {
            return null;
        }
        try {
            return UUID.fromString(current).toString();
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
