package kg.groceryerp.sales.persistence;

import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Идентификаторы продажи и её строк до вставки (D-058 п. 1, D-059): ключ идемпотентности и движения SALE
 * ссылаются на них раньше, чем записан документ.
 */
@Repository
public class SaleIds {

    private final JdbcTemplate jdbc;

    public SaleIds(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public long nextSaleId() {
        Long id = jdbc.queryForObject("SELECT nextval(pg_get_serial_sequence('sale', 'id'))", Long.class);
        if (id == null) {
            throw new IllegalStateException("no sale id");
        }
        return id;
    }

    public List<Long> nextItemIds(int count) {
        return jdbc.queryForList("SELECT nextval(pg_get_serial_sequence('sale_item', 'id')) FROM generate_series(1, ?)",
                Long.class, count);
    }
}
