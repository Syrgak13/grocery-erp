package kg.groceryerp.returns.persistence;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import kg.groceryerp.returns.api.ReturnFigures.Row;
import kg.groceryerp.sales.api.SalesFigures.Grouping;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Запросы к строкам возвратов: прежние доли по строкам продажи (BR-093) и агрегаты за период по дню возврата
 * (BR-096) — одним запросом на отчёт по индексу {@code return_item (store_id, business_date)}.
 */
@Repository
public class ReturnQueries {

    /** Уже возвращённые доли строки продажи: деньги, скидки, себестоимость. */
    public record PriorShares(BigDecimal refund, BigDecimal lineDiscount, BigDecimal receiptDiscount, BigDecimal cost) {

        public static final PriorShares NONE = new PriorShares(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO);
    }

    private static final String SUMS = """
            count(DISTINCT ri.customer_return_id) AS return_count,
            coalesce(sum(ri.quantity), 0) AS quantity,
            coalesce(sum(ri.refund_amount), 0) AS refund,
            coalesce(sum(ri.line_discount_amount), 0) AS line_discounts,
            coalesce(sum(ri.receipt_discount_amount), 0) AS receipt_discounts,
            coalesce(sum(ri.cost_amount), 0) AS cost""";

    private static final String PERIOD = "ri.store_id = :storeId AND ri.business_date BETWEEN :from AND :to";

    private static final String WITH_DOC = " FROM return_item ri JOIN customer_return r ON r.id = ri.customer_return_id"
            + " AND r.store_id = ri.store_id WHERE ";

    private final NamedParameterJdbcTemplate jdbc;

    public ReturnQueries(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Map<Long, PriorShares> priorShares(long storeId, Collection<Long> saleItemIds) {
        Map<Long, PriorShares> result = new HashMap<>();
        if (saleItemIds.isEmpty()) {
            return result;
        }
        jdbc.query("SELECT sale_item_id, sum(refund_amount) AS refund, sum(line_discount_amount) AS line_discount,"
                        + " sum(receipt_discount_amount) AS receipt_discount, sum(cost_amount) AS cost FROM return_item"
                        + " WHERE store_id = :storeId AND sale_item_id IN (:ids) GROUP BY sale_item_id",
                new MapSqlParameterSource("storeId", storeId).addValue("ids", saleItemIds),
                rs -> {
                    result.put(rs.getLong("sale_item_id"), new PriorShares(rs.getBigDecimal("refund"),
                            rs.getBigDecimal("line_discount"), rs.getBigDecimal("receipt_discount"),
                            rs.getBigDecimal("cost")));
                });
        return result;
    }

    public Row totals(long storeId, LocalDate from, LocalDate to) {
        return jdbc.queryForObject("SELECT '' AS k, NULL AS label, NULL AS unit, " + SUMS + " FROM return_item ri WHERE "
                + PERIOD, params(storeId, from, to), ReturnQueries::row);
    }

    /** Ключи совпадают с отчётом о продажах: день возврата, товар, категория, кто оформил, способ возврата. */
    public List<Row> grouped(long storeId, LocalDate from, LocalDate to, Grouping grouping, Map<Long, Long> categoryOf) {
        MapSqlParameterSource params = params(storeId, from, to);
        String sql = switch (grouping) {
            case DAY -> "SELECT ri.business_date::text AS k, NULL AS label, NULL AS unit, " + SUMS
                    + " FROM return_item ri WHERE " + PERIOD + " GROUP BY ri.business_date";
            case PRODUCT -> "SELECT ri.product_id::text AS k,"
                    + " (array_agg(ri.product_name ORDER BY ri.id DESC))[1] AS label,"
                    + " (array_agg(ri.unit ORDER BY ri.id DESC))[1] AS unit, " + SUMS
                    + " FROM return_item ri WHERE " + PERIOD + " GROUP BY ri.product_id";
            case CASHIER -> "SELECT r.posted_by::text AS k, NULL AS label, NULL AS unit, " + SUMS + WITH_DOC + PERIOD
                    + " GROUP BY r.posted_by";
            case PAYMENT_METHOD -> "SELECT r.refund_method AS k, NULL AS label, NULL AS unit, " + SUMS + WITH_DOC + PERIOD
                    + " GROUP BY r.refund_method";
            case CATEGORY -> {
                Long[] products = categoryOf.keySet().toArray(Long[]::new);
                Long[] categories = categoryOf.keySet().stream().map(categoryOf::get).toArray(Long[]::new);
                params.addValue("products", products).addValue("categories", categories);
                yield "SELECT coalesce(pc.category_id, 0)::text AS k, NULL AS label, NULL AS unit, " + SUMS
                        + " FROM return_item ri LEFT JOIN unnest(CAST(:products AS bigint[]), CAST(:categories AS bigint[]))"
                        + " AS pc (product_id, category_id) ON pc.product_id = ri.product_id WHERE " + PERIOD
                        + " GROUP BY coalesce(pc.category_id, 0)";
            }
        };
        return jdbc.query(sql, params, ReturnQueries::row);
    }

    private static MapSqlParameterSource params(long storeId, LocalDate from, LocalDate to) {
        return new MapSqlParameterSource("storeId", storeId).addValue("from", Date.valueOf(from))
                .addValue("to", Date.valueOf(to));
    }

    private static Row row(ResultSet rs, int rowNum) throws SQLException {
        return new Row(rs.getString("k"), rs.getString("label"), rs.getString("unit"), rs.getLong("return_count"),
                rs.getBigDecimal("quantity").setScale(3, RoundingMode.HALF_UP), money(rs.getBigDecimal("refund")),
                money(rs.getBigDecimal("line_discounts")), money(rs.getBigDecimal("receipt_discounts")),
                money(rs.getBigDecimal("cost")));
    }

    private static BigDecimal money(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP);
    }
}
