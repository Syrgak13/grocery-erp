package kg.groceryerp.expiration.persistence;

import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import kg.groceryerp.expiration.domain.ActionMark;
import kg.groceryerp.expiration.domain.ExpiryAction;
import kg.groceryerp.expiration.domain.RiskEvent;
import kg.groceryerp.expiration.domain.RiskLevel;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** События риска (только добавление) и отметки действий модуля expiration; каждый запрос — с {@code storeId}. */
@Repository
public class ExpiryRecords {

    private static final String ACTION_COLUMNS = "SELECT id, batch_id, action, level_at_action, linked_doc_type,"
            + " linked_doc_id, comment, done_by, done_at FROM expiry_action";

    private final NamedParameterJdbcTemplate jdbc;

    public ExpiryRecords(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Повторное событие того же уровня по партии не пишется ({@code UNIQUE}); возвращает, записано ли новое. */
    public boolean addEvent(long storeId, RiskEvent event, Instant now) {
        return jdbc.update("""
                INSERT INTO batch_risk_event (store_id, batch_id, level, risk_qty, unit_cost_at_event, event_date, created_at)
                VALUES (:storeId, :batchId, :level, :riskQty, :unitCost, :eventDate, :now)
                ON CONFLICT (store_id, batch_id, level) DO NOTHING""",
                new MapSqlParameterSource("storeId", storeId).addValue("batchId", event.batchId())
                        .addValue("level", event.level().name()).addValue("riskQty", event.riskQty())
                        .addValue("unitCost", event.unitCost()).addValue("eventDate", Date.valueOf(event.eventDate()))
                        .addValue("now", Timestamp.from(now))) == 1;
    }

    /** События с днём в периоде включительно, по дню и партии. */
    public List<RiskEvent> events(long storeId, LocalDate from, LocalDate to) {
        return jdbc.query("""
                SELECT batch_id, level, risk_qty, unit_cost_at_event, event_date FROM batch_risk_event
                WHERE store_id = :storeId AND event_date BETWEEN :from AND :to ORDER BY event_date, batch_id, id""",
                new MapSqlParameterSource("storeId", storeId).addValue("from", Date.valueOf(from)).addValue("to", Date.valueOf(to)),
                (rs, n) -> new RiskEvent(rs.getLong("batch_id"), RiskLevel.valueOf(rs.getString("level")),
                        rs.getBigDecimal("risk_qty"), rs.getBigDecimal("unit_cost_at_event"),
                        rs.getDate("event_date").toLocalDate()));
    }

    /** Записывает отметку, если такого действия по партии ещё нет; возвращает, записана ли новая. */
    public boolean addAction(long storeId, ActionMark mark) {
        return jdbc.update("""
                INSERT INTO expiry_action (store_id, batch_id, action, level_at_action, linked_doc_type, linked_doc_id,
                                           comment, done_by, done_at)
                VALUES (:storeId, :batchId, :action, :level, :docType, :docId, :comment, :doneBy, :doneAt)
                ON CONFLICT (store_id, batch_id, action) DO NOTHING""",
                new MapSqlParameterSource("storeId", storeId).addValue("batchId", mark.batchId())
                        .addValue("action", mark.action().name()).addValue("level", mark.levelAtAction().name())
                        .addValue("docType", mark.linkedDocType()).addValue("docId", mark.linkedDocId())
                        .addValue("comment", mark.comment()).addValue("doneBy", mark.doneBy())
                        .addValue("doneAt", Timestamp.from(mark.doneAt()))) == 1;
    }

    public Optional<ActionMark> action(long storeId, long batchId, ExpiryAction action) {
        return jdbc.query(ACTION_COLUMNS + " WHERE store_id = :storeId AND batch_id = :batchId AND action = :action",
                new MapSqlParameterSource("storeId", storeId).addValue("batchId", batchId)
                        .addValue("action", action.name()), ExpiryRecords::mark).stream().findFirst();
    }

    public List<ActionMark> actions(long storeId, Collection<Long> batchIds) {
        if (batchIds.isEmpty()) {
            return List.of();
        }
        return jdbc.query(ACTION_COLUMNS + " WHERE store_id = :storeId AND batch_id IN (:ids) ORDER BY done_at, id",
                new MapSqlParameterSource("storeId", storeId).addValue("ids", batchIds), ExpiryRecords::mark);
    }

    private static ActionMark mark(ResultSet rs, int rowNum) throws SQLException {
        return new ActionMark(rs.getLong("id"), rs.getLong("batch_id"), ExpiryAction.valueOf(rs.getString("action")),
                RiskLevel.valueOf(rs.getString("level_at_action")), rs.getString("linked_doc_type"),
                rs.getObject("linked_doc_id", Long.class), rs.getString("comment"), rs.getLong("done_by"),
                rs.getTimestamp("done_at").toInstant());
    }
}
