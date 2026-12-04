package kg.groceryerp.inventory.persistence;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Агрегаты по партиям: «доступно к продаже» = ACTIVE и не истёкшие (FR-072, BR-020). */
@Repository
public class StockQueries {

    private final NamedParameterJdbcTemplate jdbc;

    public StockQueries(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Map<Long, BigDecimal> available(long storeId, Collection<Long> productIds, LocalDate today) {
        Map<Long, BigDecimal> result = new HashMap<>();
        jdbc.query("""
                SELECT product_id, sum(qty_on_hand) AS qty FROM batch
                WHERE store_id = :storeId AND product_id IN (:ids) AND qty_on_hand > 0 AND status = 'ACTIVE'
                  AND (expiry_date IS NULL OR expiry_date >= :today)
                GROUP BY product_id""",
                new MapSqlParameterSource("storeId", storeId).addValue("ids", productIds).addValue("today", Date.valueOf(today)),
                rs -> {
                    result.put(rs.getLong("product_id"), rs.getBigDecimal("qty"));
                });
        return result;
    }

    public Set<Long> productsWithAvailable(long storeId, LocalDate today) {
        return new HashSet<>(jdbc.queryForList("""
                SELECT DISTINCT product_id FROM batch
                WHERE store_id = :storeId AND qty_on_hand > 0 AND status = 'ACTIVE'
                  AND (expiry_date IS NULL OR expiry_date >= :today)""",
                new MapSqlParameterSource("storeId", storeId).addValue("today", Date.valueOf(today)), Long.class));
    }

    /** Создаёт недостающие строки product_stock перед блокировкой (ALGORITHMS §5.1, шаг 5). */
    public void ensureStockRows(long storeId, Collection<Long> productIds, java.time.Instant now) {
        for (Long productId : productIds) {
            jdbc.update("""
                    INSERT INTO product_stock (store_id, product_id, qty_on_hand, updated_at)
                    VALUES (:storeId, :productId, 0, :now) ON CONFLICT DO NOTHING""",
                    new MapSqlParameterSource("storeId", storeId).addValue("productId", productId)
                            .addValue("now", java.sql.Timestamp.from(now)));
        }
    }

    public void setLockTimeout() {
        jdbc.getJdbcTemplate().execute("SET LOCAL lock_timeout = '5s'");
    }

    /** Стоимость склада (FR-076): по каждому товару round(остаток × средняя, 2), затем сумма. */
    public record StockValue(BigDecimal totalValue, int productCount, BigDecimal totalQty) {
    }

    public StockValue stockValue(long storeId) {
        return jdbc.queryForObject("""
                SELECT coalesce(sum(round(qty_on_hand * coalesce(avg_cost, 0), 2)), 0) AS total,
                       count(*) AS products, coalesce(sum(qty_on_hand), 0) AS qty
                FROM product_stock WHERE store_id = :storeId AND qty_on_hand > 0""",
                new MapSqlParameterSource("storeId", storeId),
                (rs, n) -> new StockValue(rs.getBigDecimal("total").setScale(2), rs.getInt("products"),
                        rs.getBigDecimal("qty").setScale(3)));
    }

    /** Сверка (FR-075): остаток партии ≠ сумме её движений. */
    public java.util.List<Mismatch> batchVsMovements(long storeId) {
        return jdbc.query("""
                SELECT b.product_id, b.id AS batch_id, coalesce(m.total, 0) AS expected, b.qty_on_hand AS actual
                FROM batch b
                LEFT JOIN (SELECT batch_id, sum(qty_delta) AS total FROM stock_movement
                           WHERE store_id = :storeId GROUP BY batch_id) m ON m.batch_id = b.id
                WHERE b.store_id = :storeId AND b.qty_on_hand <> coalesce(m.total, 0)
                ORDER BY b.id""",
                new MapSqlParameterSource("storeId", storeId),
                (rs, n) -> new Mismatch(rs.getLong("product_id"), rs.getLong("batch_id"), rs.getBigDecimal("expected"),
                        rs.getBigDecimal("actual")));
    }

    /** Сверка (FR-075): {@code product_stock} ≠ сумме остатков партий товара. */
    public java.util.List<Mismatch> productVsBatches(long storeId) {
        return jdbc.query("""
                SELECT s.product_id, coalesce(b.total, 0) AS expected, s.qty_on_hand AS actual
                FROM product_stock s
                LEFT JOIN (SELECT product_id, sum(qty_on_hand) AS total FROM batch
                           WHERE store_id = :storeId GROUP BY product_id) b ON b.product_id = s.product_id
                WHERE s.store_id = :storeId AND s.qty_on_hand <> coalesce(b.total, 0)
                ORDER BY s.product_id""",
                new MapSqlParameterSource("storeId", storeId),
                (rs, n) -> new Mismatch(rs.getLong("product_id"), null, rs.getBigDecimal("expected"),
                        rs.getBigDecimal("actual")));
    }

    public record Mismatch(long productId, Long batchId, BigDecimal expected, BigDecimal actual) {
    }
}
