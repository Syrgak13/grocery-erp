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
}
