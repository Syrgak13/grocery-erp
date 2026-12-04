package kg.groceryerp.shared.audit;

import java.util.Map;

/**
 * Событие журнала аудита (FR-211, DATABASE §3.11). В {@code oldValue}/{@code newValue} никогда
 * не кладутся пароли, хеши и токены (SECURITY §8.4).
 *
 * @param storeId {@code null} только для событий без магазина (неудачный вход с неизвестным логином)
 * @param userId  {@code null} для анонимных событий
 */
public record AuditEvent(Long storeId, Long userId, String eventType, String entityType, Long entityId,
                         Map<String, Object> oldValue, Map<String, Object> newValue) {

    public static AuditEvent of(Long storeId, Long userId, String eventType) {
        return new AuditEvent(storeId, userId, eventType, null, null, null, null);
    }

    public AuditEvent entity(String type, Long id) {
        return new AuditEvent(storeId, userId, eventType, type, id, oldValue, newValue);
    }

    public AuditEvent change(Map<String, Object> before, Map<String, Object> after) {
        return new AuditEvent(storeId, userId, eventType, entityType, entityId, before, after);
    }
}
