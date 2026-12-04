package kg.groceryerp.sales.persistence;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import kg.groceryerp.sales.api.SaleReturns.SoldLine;
import kg.groceryerp.sales.api.SaleReturns.SoldPart;
import kg.groceryerp.sales.api.SaleReturns.SoldSale;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Чтение продажи для возврата и учёт возвращённого (ALGORITHMS §5.3). Через JDBC, а не через сущности:
 * после {@code FOR UPDATE} строки должны быть прочитаны заново, без кеша сессии Hibernate. Каждый запрос
 * ограничен {@code store_id} (CLAUDE.md, правило 4).
 */
@Repository
public class SaleReturnQueries {

    private final NamedParameterJdbcTemplate jdbc;

    public SaleReturnQueries(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<SoldSale> find(long storeId, long saleId, boolean lock) {
        MapSqlParameterSource params = new MapSqlParameterSource("storeId", storeId).addValue("saleId", saleId);
        List<SoldSale> header = jdbc.query("SELECT id, number, cashier_id, payment_method, total_amount, business_date,"
                + " posted_at FROM sale WHERE store_id = :storeId AND id = :saleId" + (lock ? " FOR UPDATE" : ""),
                params, (rs, n) -> new SoldSale(rs.getLong("id"), rs.getLong("number"), rs.getLong("cashier_id"),
                        rs.getString("payment_method"), rs.getBigDecimal("total_amount"),
                        rs.getObject("business_date", java.time.LocalDate.class),
                        rs.getTimestamp("posted_at").toInstant(), List.of()));
        if (header.isEmpty()) {
            return Optional.empty();
        }
        Map<Long, List<SoldPart>> parts = new LinkedHashMap<>();
        jdbc.query("SELECT a.id, a.sale_item_id, a.batch_id, a.quantity, a.returned_qty FROM sale_batch_allocation a"
                + " JOIN sale_item si ON si.id = a.sale_item_id AND si.store_id = a.store_id"
                + " WHERE a.store_id = :storeId AND si.sale_id = :saleId ORDER BY a.id", params, rs -> {
                    parts.computeIfAbsent(rs.getLong("sale_item_id"), k -> new ArrayList<>())
                            .add(new SoldPart(rs.getLong("id"), rs.getLong("batch_id"), rs.getBigDecimal("quantity"),
                                    rs.getBigDecimal("returned_qty")));
                });
        List<SoldLine> lines = jdbc.query("SELECT id, line_no, product_id, product_name, unit, quantity, total_amount,"
                + " line_discount_amount, receipt_discount_amount, unit_cost, cost_amount, returned_qty, returned_amount"
                + " FROM sale_item WHERE store_id = :storeId AND sale_id = :saleId ORDER BY line_no", params,
                (rs, n) -> line(rs, parts.getOrDefault(rs.getLong("id"), List.of())));
        SoldSale sale = header.get(0);
        return Optional.of(new SoldSale(sale.id(), sale.number(), sale.cashierId(), sale.paymentMethod(),
                sale.totalAmount(), sale.businessDate(), sale.postedAt(), lines));
    }

    public Optional<Long> findIdByNumber(long storeId, long number) {
        return jdbc.queryForList("SELECT id FROM sale WHERE store_id = :storeId AND number = :number",
                new MapSqlParameterSource("storeId", storeId).addValue("number", number), Long.class).stream().findFirst();
    }

    public void addReturnedToLine(long storeId, long saleItemId, BigDecimal quantity, BigDecimal amount) {
        int updated = jdbc.update("UPDATE sale_item SET returned_qty = returned_qty + :qty,"
                + " returned_amount = returned_amount + :amount WHERE store_id = :storeId AND id = :id",
                new MapSqlParameterSource("storeId", storeId).addValue("id", saleItemId).addValue("qty", quantity)
                        .addValue("amount", amount));
        requireOne(updated, "sale_item", saleItemId);
    }

    public void addReturnedToPart(long storeId, long allocationId, BigDecimal quantity) {
        int updated = jdbc.update("UPDATE sale_batch_allocation SET returned_qty = returned_qty + :qty"
                + " WHERE store_id = :storeId AND id = :id",
                new MapSqlParameterSource("storeId", storeId).addValue("id", allocationId).addValue("qty", quantity));
        requireOne(updated, "sale_batch_allocation", allocationId);
    }

    private static void requireOne(int updated, String table, long id) {
        if (updated != 1) {
            throw new IllegalStateException(table + " " + id + " not found in store");
        }
    }

    private static SoldLine line(ResultSet rs, List<SoldPart> parts) throws SQLException {
        return new SoldLine(rs.getLong("id"), rs.getInt("line_no"), rs.getLong("product_id"), rs.getString("product_name"),
                rs.getString("unit"), rs.getBigDecimal("quantity"), rs.getBigDecimal("total_amount"),
                rs.getBigDecimal("line_discount_amount"), rs.getBigDecimal("receipt_discount_amount"),
                rs.getBigDecimal("unit_cost"), rs.getBigDecimal("cost_amount"), rs.getBigDecimal("returned_qty"),
                rs.getBigDecimal("returned_amount"), List.copyOf(parts));
    }
}
