package kg.groceryerp.shared.audit;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Чтение журнала аудита для OWNER (FR-212): только свой магазин, новые сверху, курсорная пагинация (API.md §1.1).
 * Курсор — непрозрачная строка с временем и id последней строки страницы; порядок {@code created_at DESC, id DESC}
 * стабилен и при одинаковом времени.
 */
@Component
public class AuditTrail {

    public static final int DEFAULT_SIZE = 50;
    public static final int MAX_SIZE = 100;

    /** Фильтры; {@code from} включительно, {@code to} не включительно, любые могут быть {@code null}. */
    public record Filter(Instant from, Instant to, Long userId, String eventType) {
    }

    public record Entry(long id, Instant createdAt, Long userId, String eventType, String entityType, Long entityId,
                        Map<String, Object> oldValue, Map<String, Object> newValue) {
    }

    public record Page(List<Entry> items, String nextCursor) {
    }

    private static final TypeReference<Map<String, Object>> MAP = new TypeReference<>() {
    };

    private final JdbcClient jdbc;
    private final JsonMapper json;

    public AuditTrail(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    @Transactional(readOnly = true)
    public Page page(long storeId, Filter filter, String cursor, int size) {
        if (size < 1 || size > MAX_SIZE) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "size", Map.of("min", 1, "max", MAX_SIZE));
        }
        Cursor after = cursor == null || cursor.isBlank() ? null : Cursor.decode(cursor);
        StringBuilder sql = new StringBuilder("""
                SELECT id, created_at, user_id, event_type, entity_type, entity_id,
                       old_value::text AS old_value, new_value::text AS new_value
                  FROM audit_log
                 WHERE store_id = :storeId""");
        Map<String, Object> spec = new LinkedHashMap<>();
        spec.put("storeId", storeId);
        if (filter.from() != null) {
            sql.append(" AND created_at >= :from");
            spec.put("from", filter.from().atOffset(ZoneOffset.UTC));
        }
        if (filter.to() != null) {
            sql.append(" AND created_at < :to");
            spec.put("to", filter.to().atOffset(ZoneOffset.UTC));
        }
        if (filter.userId() != null) {
            sql.append(" AND user_id = :userId");
            spec.put("userId", filter.userId());
        }
        if (filter.eventType() != null) {
            sql.append(" AND event_type = :eventType");
            spec.put("eventType", filter.eventType());
        }
        if (after != null) {
            sql.append(" AND (created_at, id) < (:afterAt, :afterId)");
            spec.put("afterAt", after.at().atOffset(ZoneOffset.UTC));
            spec.put("afterId", after.id());
        }
        sql.append(" ORDER BY created_at DESC, id DESC LIMIT :limit");
        spec.put("limit", size + 1);
        List<Entry> rows = new ArrayList<>(jdbc.sql(sql.toString()).params(spec)
                .query((rs, n) -> new Entry(rs.getLong("id"), toInstant(rs.getObject("created_at", OffsetDateTime.class)),
                        rs.getObject("user_id", Long.class), rs.getString("event_type"),
                        rs.getString("entity_type"), rs.getObject("entity_id", Long.class),
                        read(rs.getString("old_value")), read(rs.getString("new_value"))))
                .list());
        String next = null;
        if (rows.size() > size) {
            rows.removeLast();
            Entry last = rows.getLast();
            next = new Cursor(last.createdAt(), last.id()).encode();
        }
        return new Page(rows, next);
    }

    private Map<String, Object> read(String value) {
        return value == null ? null : json.readValue(value, MAP);
    }

    private static Instant toInstant(OffsetDateTime value) {
        return value.toInstant();
    }

    record Cursor(Instant at, long id) {

        String encode() {
            String raw = at.toString() + "|" + id;
            return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
        }

        static Cursor decode(String value) {
            try {
                String raw = new String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8);
                int bar = raw.indexOf('|');
                return new Cursor(Instant.parse(raw.substring(0, bar)), Long.parseLong(raw.substring(bar + 1)));
            } catch (RuntimeException e) {
                throw BusinessException.forField(ErrorCode.VALIDATION_FORMAT, "cursor");
            }
        }
    }
}
