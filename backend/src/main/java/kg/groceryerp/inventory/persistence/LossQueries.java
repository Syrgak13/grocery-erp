package kg.groceryerp.inventory.persistence;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import kg.groceryerp.inventory.api.LossFigures.Grouping;
import kg.groceryerp.inventory.api.LossFigures.Row;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Агрегаты списаний и инвентаризаций за период по дню документа (ALGORITHMS §9.1). */
@Repository
public class LossQueries {

    /** Строки документа отмены идут с минусом: отмена уменьшает потери в свой день. */
    private static final String SIGN = "CASE WHEN w.kind = 'REVERSAL' THEN -1 ELSE 1 END";

    private static final String FROM = " FROM write_off_item wi JOIN write_off w ON w.id = wi.write_off_id"
            + " AND w.store_id = wi.store_id WHERE w.store_id = :storeId AND w.business_date BETWEEN :from AND :to";

    private static final String SUMS = " count(DISTINCT w.id) AS documents, coalesce(sum(" + SIGN
            + " * wi.quantity), 0) AS quantity, coalesce(sum(" + SIGN + " * wi.cost_amount), 0) AS cost";

    private final NamedParameterJdbcTemplate jdbc;

    public LossQueries(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public BigDecimal writeOffTotal(long storeId, LocalDate from, LocalDate to) {
        BigDecimal value = jdbc.queryForObject("SELECT coalesce(sum(" + SIGN + " * wi.cost_amount), 0)" + FROM,
                params(storeId, from, to), BigDecimal.class);
        return money(value);
    }

    /** Недостача ({@code diff_qty < 0}) — плюс к потерям, излишек — минус; {@code cost_amount} всегда ≥ 0. */
    public BigDecimal stockCountNet(long storeId, LocalDate from, LocalDate to) {
        BigDecimal value = jdbc.queryForObject("""
                SELECT coalesce(sum(CASE WHEN ci.diff_qty < 0 THEN ci.cost_amount
                                         WHEN ci.diff_qty > 0 THEN -ci.cost_amount ELSE 0 END), 0)
                FROM stock_count_item ci JOIN stock_count c ON c.id = ci.stock_count_id AND c.store_id = ci.store_id
                WHERE c.store_id = :storeId AND c.status = 'POSTED' AND c.business_date BETWEEN :from AND :to
                  AND ci.cost_amount IS NOT NULL""", params(storeId, from, to), BigDecimal.class);
        return money(value);
    }

    public List<Row> writeOffs(long storeId, LocalDate from, LocalDate to, Grouping grouping, Map<Long, Long> categoryOf) {
        MapSqlParameterSource params = params(storeId, from, to);
        String sql = switch (grouping) {
            case REASON -> "SELECT wi.reason AS k, NULL AS label, NULL AS unit," + SUMS + FROM
                    + " GROUP BY wi.reason ORDER BY cost DESC, wi.reason";
            case PRODUCT -> "SELECT wi.product_id::text AS k, (array_agg(wi.product_name ORDER BY wi.id DESC))[1] AS label,"
                    + " (array_agg(wi.unit ORDER BY wi.id DESC))[1] AS unit," + SUMS + FROM
                    + " GROUP BY wi.product_id ORDER BY cost DESC, wi.product_id";
            case CATEGORY -> {
                params.addValue("products", categoryOf.keySet().toArray(Long[]::new))
                        .addValue("categories", categoryOf.keySet().stream().map(categoryOf::get).toArray(Long[]::new));
                yield "SELECT coalesce(pc.category_id, 0)::text AS k, NULL AS label, NULL AS unit," + SUMS
                        + " FROM write_off_item wi JOIN write_off w ON w.id = wi.write_off_id AND w.store_id = wi.store_id"
                        + " LEFT JOIN unnest(CAST(:products AS bigint[]), CAST(:categories AS bigint[]))"
                        + " AS pc (product_id, category_id) ON pc.product_id = wi.product_id"
                        + " WHERE w.store_id = :storeId AND w.business_date BETWEEN :from AND :to"
                        + " GROUP BY coalesce(pc.category_id, 0) ORDER BY cost DESC, 1";
            }
        };
        return jdbc.query(sql, params, (rs, n) -> new Row(rs.getString("k"), rs.getString("label"), rs.getString("unit"),
                rs.getLong("documents"), rs.getBigDecimal("quantity"), money(rs.getBigDecimal("cost"))));
    }

    private static MapSqlParameterSource params(long storeId, LocalDate from, LocalDate to) {
        return new MapSqlParameterSource("storeId", storeId).addValue("from", Date.valueOf(from))
                .addValue("to", Date.valueOf(to));
    }

    private static BigDecimal money(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }
}
