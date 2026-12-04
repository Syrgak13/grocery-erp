package kg.groceryerp.returns.persistence;

import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Идентификаторы возврата и строк до вставки (D-058 п. 1): ключ идемпотентности и движения ссылаются на них. */
@Repository
public class ReturnIds {

    private final JdbcTemplate jdbc;

    public ReturnIds(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public long nextReturnId() {
        Long id = jdbc.queryForObject("SELECT nextval(pg_get_serial_sequence('customer_return', 'id'))", Long.class);
        if (id == null) {
            throw new IllegalStateException("no customer_return id");
        }
        return id;
    }

    public List<Long> nextItemIds(int count) {
        return jdbc.queryForList(
                "SELECT nextval(pg_get_serial_sequence('return_item', 'id')) FROM generate_series(1, ?)", Long.class, count);
    }
}
