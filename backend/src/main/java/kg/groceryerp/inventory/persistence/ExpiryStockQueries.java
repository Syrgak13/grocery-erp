package kg.groceryerp.inventory.persistence;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import kg.groceryerp.inventory.api.ExpiryStock.BatchStock;
import kg.groceryerp.inventory.api.ExpiryStock.ProductCost;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Чтение партий со сроком одним запросом на магазин (индекс {@code ix_batch_expiry}). */
@Repository
public class ExpiryStockQueries {

    private static final String COLUMNS = "SELECT id, number, product_id, expiry_date, qty_on_hand,"
            + " status = 'BLOCKED' AS blocked, markdown_price FROM batch";

    private final NamedParameterJdbcTemplate jdbc;

    public ExpiryStockQueries(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<BatchStock> batchesWithExpiry(long storeId) {
        return jdbc.query(COLUMNS + " WHERE store_id = :storeId AND qty_on_hand > 0 AND expiry_date IS NOT NULL"
                        + " AND status IN ('ACTIVE', 'BLOCKED') ORDER BY product_id, expiry_date, received_at, id",
                new MapSqlParameterSource("storeId", storeId), ExpiryStockQueries::batch);
    }

    public List<BatchStock> batchesWithStock(long storeId) {
        return jdbc.query(COLUMNS + " WHERE store_id = :storeId AND qty_on_hand > 0"
                        + " AND status IN ('ACTIVE', 'BLOCKED')"
                        + " ORDER BY product_id, expiry_date NULLS LAST, received_at, id",
                new MapSqlParameterSource("storeId", storeId), ExpiryStockQueries::batch);
    }

    public Optional<BatchStock> batch(long storeId, long batchId) {
        return jdbc.query(COLUMNS + " WHERE store_id = :storeId AND id = :id",
                new MapSqlParameterSource("storeId", storeId).addValue("id", batchId), ExpiryStockQueries::batch)
                .stream().findFirst();
    }

    public Map<Long, ProductCost> productCosts(long storeId, Collection<Long> productIds) {
        Map<Long, ProductCost> result = new HashMap<>();
        if (productIds.isEmpty()) {
            return result;
        }
        jdbc.query("SELECT product_id, coalesce(avg_cost, 0) AS avg_cost, first_receipt_date FROM product_stock"
                        + " WHERE store_id = :storeId AND product_id IN (:ids)",
                new MapSqlParameterSource("storeId", storeId).addValue("ids", productIds), rs -> {
                    Date first = rs.getDate("first_receipt_date");
                    result.put(rs.getLong("product_id"), new ProductCost(rs.getLong("product_id"),
                            rs.getBigDecimal("avg_cost"), first == null ? null : first.toLocalDate()));
                });
        return result;
    }

    public boolean writeOffHasBatch(long storeId, long writeOffId, long batchId, String reason) {
        Boolean found = jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM write_off_item wi JOIN write_off w"
                        + " ON w.id = wi.write_off_id AND w.store_id = wi.store_id WHERE w.store_id = :storeId"
                        + " AND w.id = :writeOffId AND w.kind <> 'REVERSAL' AND wi.batch_id = :batchId"
                        + " AND (CAST(:reason AS text) IS NULL OR wi.reason = :reason))",
                new MapSqlParameterSource("storeId", storeId).addValue("writeOffId", writeOffId)
                        .addValue("batchId", batchId).addValue("reason", reason), Boolean.class);
        return Boolean.TRUE.equals(found);
    }

    private static BatchStock batch(ResultSet rs, int rowNum) throws SQLException {
        Date expiry = rs.getDate("expiry_date");
        return new BatchStock(rs.getLong("id"), rs.getLong("number"), rs.getLong("product_id"),
                expiry == null ? null : expiry.toLocalDate(), rs.getBigDecimal("qty_on_hand"),
                rs.getBoolean("blocked"), rs.getBigDecimal("markdown_price"));
    }
}
