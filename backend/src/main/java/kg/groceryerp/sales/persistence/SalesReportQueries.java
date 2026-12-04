package kg.groceryerp.sales.persistence;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import kg.groceryerp.sales.api.SalesFigures.Grouping;
import kg.groceryerp.sales.api.SalesFigures.Row;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Агрегаты строк продаж за период (ALGORITHMS §9.1): один SQL-запрос на отчёт по индексу
 * {@code sale_item (store_id, business_date)}. Себестоимость — {@code sale_item.cost_amount}, зафиксированная
 * при продаже (AC-REP-02), а не пересчёт.
 */
@Repository
public class SalesReportQueries {

    private static final String SUMS = """
            count(DISTINCT si.sale_id) AS sale_count,
            coalesce(sum(si.quantity), 0) AS quantity,
            coalesce(sum(si.gross_amount), 0) AS gross,
            coalesce(sum(si.markdown_amount), 0) AS markdown,
            coalesce(sum(si.line_discount_amount), 0) AS line_discounts,
            coalesce(sum(si.receipt_discount_amount), 0) AS receipt_discounts,
            coalesce(sum(si.total_amount), 0) AS revenue,
            coalesce(sum(si.cost_amount), 0) AS cost""";

    private static final String PERIOD = "si.store_id = :storeId AND si.business_date BETWEEN :from AND :to";

    private final NamedParameterJdbcTemplate jdbc;

    public SalesReportQueries(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Row totals(long storeId, LocalDate from, LocalDate to) {
        return jdbc.queryForObject("SELECT '' AS k, NULL AS label, NULL AS unit, " + SUMS
                + " FROM sale_item si WHERE " + PERIOD, params(storeId, from, to), SalesReportQueries::row);
    }

    public List<Row> grouped(long storeId, LocalDate from, LocalDate to, Grouping grouping, Map<Long, Long> categoryOf) {
        MapSqlParameterSource params = params(storeId, from, to);
        String sql = switch (grouping) {
            case DAY -> "SELECT si.business_date::text AS k, NULL AS label, NULL AS unit, " + SUMS
                    + " FROM sale_item si WHERE " + PERIOD + " GROUP BY si.business_date ORDER BY si.business_date";
            case PRODUCT -> "SELECT si.product_id::text AS k,"
                    + " (array_agg(si.product_name ORDER BY si.id DESC))[1] AS label,"
                    + " (array_agg(si.unit ORDER BY si.id DESC))[1] AS unit, " + SUMS
                    + " FROM sale_item si WHERE " + PERIOD + " GROUP BY si.product_id ORDER BY revenue DESC, si.product_id";
            case CASHIER -> "SELECT s.cashier_id::text AS k, NULL AS label, NULL AS unit, " + SUMS
                    + " FROM sale_item si JOIN sale s ON s.id = si.sale_id AND s.store_id = si.store_id WHERE " + PERIOD
                    + " GROUP BY s.cashier_id ORDER BY revenue DESC, s.cashier_id";
            case PAYMENT_METHOD -> "SELECT s.payment_method AS k, NULL AS label, NULL AS unit, " + SUMS
                    + " FROM sale_item si JOIN sale s ON s.id = si.sale_id AND s.store_id = si.store_id WHERE " + PERIOD
                    + " GROUP BY s.payment_method ORDER BY revenue DESC, s.payment_method";
            case CATEGORY -> {
                Long[] products = categoryOf.keySet().toArray(Long[]::new);
                Long[] categories = categoryOf.keySet().stream().map(categoryOf::get).toArray(Long[]::new);
                params.addValue("products", products).addValue("categories", categories);
                yield "SELECT coalesce(pc.category_id, 0)::text AS k, NULL AS label, NULL AS unit, " + SUMS
                        + " FROM sale_item si LEFT JOIN unnest(CAST(:products AS bigint[]), CAST(:categories AS bigint[]))"
                        + " AS pc (product_id, category_id) ON pc.product_id = si.product_id WHERE " + PERIOD
                        + " GROUP BY coalesce(pc.category_id, 0) ORDER BY revenue DESC, 1";
            }
        };
        return jdbc.query(sql, params, SalesReportQueries::row);
    }

    private static MapSqlParameterSource params(long storeId, LocalDate from, LocalDate to) {
        return new MapSqlParameterSource("storeId", storeId).addValue("from", Date.valueOf(from))
                .addValue("to", Date.valueOf(to));
    }

    private static Row row(ResultSet rs, int rowNum) throws SQLException {
        return new Row(rs.getString("k"), rs.getString("label"), rs.getString("unit"), rs.getLong("sale_count"),
                rs.getBigDecimal("quantity"), money(rs.getBigDecimal("gross")), money(rs.getBigDecimal("markdown")),
                money(rs.getBigDecimal("line_discounts")), money(rs.getBigDecimal("receipt_discounts")),
                money(rs.getBigDecimal("revenue")), money(rs.getBigDecimal("cost")));
    }

    private static BigDecimal money(BigDecimal value) {
        return value.setScale(2, java.math.RoundingMode.HALF_UP);
    }
}
