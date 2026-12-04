package kg.groceryerp.inventory.application;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import kg.groceryerp.inventory.persistence.StockQueries;
import kg.groceryerp.inventory.persistence.StockQueries.Mismatch;
import kg.groceryerp.shared.security.CurrentUser;
import kg.groceryerp.shared.time.BusinessClock;
import kg.groceryerp.stores.api.StoreDirectory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Ночная сверка инвариантов (FR-075, AC-INV-04): остаток партии = сумма её движений, {@code product_stock} =
 * сумма партий. Только читает данные и записывает результат — ничего не исправляет: расхождение разбирает
 * человек, а не автоматика (D-058).
 */
@Service
public class ReconciliationService {

    private static final Logger log = LoggerFactory.getLogger(ReconciliationService.class);

    public enum Trigger { SCHEDULED, MANUAL }

    public enum IssueKind { BATCH_VS_MOVEMENTS, PRODUCT_VS_BATCHES }

    public record Issue(IssueKind kind, long productId, Long batchId, BigDecimal expected, BigDecimal actual) {
    }

    public record Run(long id, Trigger trigger, Instant startedAt, Instant finishedAt, int issueCount, List<Issue> issues) {
    }

    private final StockQueries queries;
    private final NamedParameterJdbcTemplate jdbc;
    private final StoreDirectory stores;
    private final BusinessClock clock;
    private final TransactionTemplate tx;

    public ReconciliationService(StockQueries queries, NamedParameterJdbcTemplate jdbc, StoreDirectory stores,
                                 BusinessClock clock, TransactionTemplate tx) {
        this.queries = queries;
        this.jdbc = jdbc;
        this.stores = stores;
        this.clock = clock;
        this.tx = tx;
    }

    /** Каждую ночь в 03:00 по Бишкеку, по каждому магазину отдельной транзакцией. */
    @Scheduled(cron = "${app.reconciliation.cron:0 0 3 * * *}", zone = "Asia/Bishkek")
    public void nightly() {
        for (Long storeId : stores.activeStoreIds()) {
            try {
                Run run = tx.execute(status -> runFor(storeId, Trigger.SCHEDULED, null));
                if (run != null && run.issueCount() > 0) {
                    log.warn("Reconciliation found {} issue(s) in store {}", run.issueCount(), storeId);
                }
            } catch (RuntimeException e) {
                log.error("Reconciliation failed for store {}", storeId, e);
            }
        }
    }

    @Transactional
    public Run runManually(CurrentUser user) {
        return runFor(user.storeId(), Trigger.MANUAL, user.userId());
    }

    @Transactional(readOnly = true)
    public Optional<Run> latest(CurrentUser user) {
        List<Run> runs = jdbc.query("""
                SELECT id, trigger_type, started_at, finished_at, issue_count FROM reconciliation_run
                WHERE store_id = :storeId ORDER BY started_at DESC, id DESC LIMIT 1""",
                new MapSqlParameterSource("storeId", user.storeId()),
                (rs, n) -> new Run(rs.getLong("id"), Trigger.valueOf(rs.getString("trigger_type")),
                        rs.getTimestamp("started_at").toInstant(), rs.getTimestamp("finished_at").toInstant(),
                        rs.getInt("issue_count"), List.of()));
        if (runs.isEmpty()) {
            return Optional.empty();
        }
        Run run = runs.getFirst();
        List<Issue> issues = jdbc.query("""
                SELECT kind, product_id, batch_id, expected, actual FROM reconciliation_issue
                WHERE store_id = :storeId AND run_id = :runId ORDER BY id""",
                new MapSqlParameterSource("storeId", user.storeId()).addValue("runId", run.id()),
                (rs, n) -> new Issue(IssueKind.valueOf(rs.getString("kind")), rs.getLong("product_id"),
                        (Long) rs.getObject("batch_id", Long.class), rs.getBigDecimal("expected"), rs.getBigDecimal("actual")));
        return Optional.of(new Run(run.id(), run.trigger(), run.startedAt(), run.finishedAt(), run.issueCount(), issues));
    }

    Run runFor(long storeId, Trigger trigger, Long userId) {
        Instant started = clock.now();
        List<Issue> issues = new ArrayList<>();
        for (Mismatch m : queries.batchVsMovements(storeId)) {
            issues.add(new Issue(IssueKind.BATCH_VS_MOVEMENTS, m.productId(), m.batchId(), m.expected(), m.actual()));
        }
        for (Mismatch m : queries.productVsBatches(storeId)) {
            issues.add(new Issue(IssueKind.PRODUCT_VS_BATCHES, m.productId(), null, m.expected(), m.actual()));
        }
        Instant finished = clock.now();
        GeneratedKeyHolder key = new GeneratedKeyHolder();
        jdbc.update("""
                INSERT INTO reconciliation_run (store_id, trigger_type, started_at, finished_at, issue_count, started_by)
                VALUES (:storeId, :trigger, :started, :finished, :count, :userId)""",
                new MapSqlParameterSource("storeId", storeId).addValue("trigger", trigger.name())
                        .addValue("started", Timestamp.from(started)).addValue("finished", Timestamp.from(finished))
                        .addValue("count", issues.size()).addValue("userId", userId),
                key, new String[] {"id"});
        long runId = key.getKey().longValue();
        for (Issue issue : issues) {
            jdbc.update("""
                    INSERT INTO reconciliation_issue (store_id, run_id, kind, product_id, batch_id, expected, actual)
                    VALUES (:storeId, :runId, :kind, :productId, :batchId, :expected, :actual)""",
                    new MapSqlParameterSource("storeId", storeId).addValue("runId", runId)
                            .addValue("kind", issue.kind().name()).addValue("productId", issue.productId())
                            .addValue("batchId", issue.batchId()).addValue("expected", issue.expected())
                            .addValue("actual", issue.actual()));
        }
        return new Run(runId, trigger, started, finished, issues.size(), issues);
    }
}
