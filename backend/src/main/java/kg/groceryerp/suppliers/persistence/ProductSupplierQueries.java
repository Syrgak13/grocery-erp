package kg.groceryerp.suppliers.persistence;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import kg.groceryerp.suppliers.api.ProductSuppliers.Link;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Таблица {@code product_supplier}; каждый запрос ограничен магазином. */
@Repository
public class ProductSupplierQueries {

    private static final String COLUMNS = "SELECT product_id, supplier_id, lead_time_days, last_purchase_price,"
            + " last_purchase_at FROM product_supplier";

    private final NamedParameterJdbcTemplate jdbc;

    public ProductSupplierQueries(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Link> links(long storeId) {
        return jdbc.query(COLUMNS + " WHERE store_id = :storeId", new MapSqlParameterSource("storeId", storeId),
                ProductSupplierQueries::link);
    }

    public List<Link> linksOf(long storeId, long productId) {
        return jdbc.query(COLUMNS + " WHERE store_id = :storeId AND product_id = :productId"
                        + " ORDER BY last_purchase_at DESC NULLS LAST, supplier_id",
                new MapSqlParameterSource("storeId", storeId).addValue("productId", productId),
                ProductSupplierQueries::link);
    }

    public void recordPurchase(long storeId, long productId, long supplierId, BigDecimal unitCost, Instant at) {
        jdbc.update("INSERT INTO product_supplier (store_id, product_id, supplier_id, last_purchase_price,"
                        + " last_purchase_at) VALUES (:storeId, :productId, :supplierId, :price, :at)"
                        + " ON CONFLICT (store_id, product_id, supplier_id) DO UPDATE SET"
                        + " last_purchase_price = EXCLUDED.last_purchase_price,"
                        + " last_purchase_at = EXCLUDED.last_purchase_at",
                new MapSqlParameterSource("storeId", storeId).addValue("productId", productId)
                        .addValue("supplierId", supplierId).addValue("price", unitCost)
                        .addValue("at", Timestamp.from(at)));
    }

    public void setLeadTime(long storeId, long productId, long supplierId, Integer leadTimeDays) {
        jdbc.update("INSERT INTO product_supplier (store_id, product_id, supplier_id, lead_time_days)"
                        + " VALUES (:storeId, :productId, :supplierId, :lead)"
                        + " ON CONFLICT (store_id, product_id, supplier_id) DO UPDATE SET"
                        + " lead_time_days = EXCLUDED.lead_time_days",
                new MapSqlParameterSource("storeId", storeId).addValue("productId", productId)
                        .addValue("supplierId", supplierId).addValue("lead", leadTimeDays));
    }

    private static Link link(ResultSet rs, int rowNum) throws SQLException {
        int lead = rs.getInt("lead_time_days");
        Integer leadTime = rs.wasNull() ? null : lead;
        Timestamp at = rs.getTimestamp("last_purchase_at");
        return new Link(rs.getLong("product_id"), rs.getLong("supplier_id"), leadTime,
                rs.getBigDecimal("last_purchase_price"), at == null ? null : at.toInstant());
    }
}
