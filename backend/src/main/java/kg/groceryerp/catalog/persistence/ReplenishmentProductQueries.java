package kg.groceryerp.catalog.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import kg.groceryerp.catalog.api.ProductCatalog.ReplenishmentProduct;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Параметры пополнения всех товаров магазина одним запросом (AC-REPL-08: 3 000 товаров). */
@Repository
public class ReplenishmentProductQueries {

    private static final String COLUMNS = "SELECT id, code, name, unit, category_id, active, track_expiry,"
            + " shelf_life_days, preferred_supplier_id, safety_days, order_multiple, min_order_qty FROM product";

    private final NamedParameterJdbcTemplate jdbc;

    public ReplenishmentProductQueries(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<ReplenishmentProduct> active(long storeId) {
        return jdbc.query(COLUMNS + " WHERE store_id = :storeId AND active ORDER BY id",
                new MapSqlParameterSource("storeId", storeId), ReplenishmentProductQueries::row);
    }

    public Optional<ReplenishmentProduct> one(long storeId, long productId) {
        return jdbc.query(COLUMNS + " WHERE store_id = :storeId AND id = :id",
                new MapSqlParameterSource("storeId", storeId).addValue("id", productId),
                ReplenishmentProductQueries::row).stream().findFirst();
    }

    private static ReplenishmentProduct row(ResultSet rs, int rowNum) throws SQLException {
        return new ReplenishmentProduct(rs.getLong("id"), rs.getInt("code"), rs.getString("name"),
                rs.getString("unit"), nullableLong(rs, "category_id"), rs.getBoolean("active"),
                rs.getBoolean("track_expiry"), nullableInt(rs, "shelf_life_days"),
                nullableLong(rs, "preferred_supplier_id"), nullableInt(rs, "safety_days"),
                rs.getBigDecimal("order_multiple"), rs.getBigDecimal("min_order_qty"));
    }

    private static Long nullableLong(ResultSet rs, String column) throws SQLException {
        long value = rs.getLong(column);
        return rs.wasNull() ? null : value;
    }

    private static Integer nullableInt(ResultSet rs, String column) throws SQLException {
        int value = rs.getInt(column);
        return rs.wasNull() ? null : value;
    }
}
