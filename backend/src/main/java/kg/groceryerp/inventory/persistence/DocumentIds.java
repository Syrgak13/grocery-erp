package kg.groceryerp.inventory.persistence;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Идентификатор нового документа до его вставки (D-058): ключ идемпотентности записывается первым,
 * до блокировок остатков, и уже должен ссылаться на документ. Пропуски в id допустимы — номер
 * документа для людей выдаёт {@code DocumentSequence} без пропусков.
 */
@Repository
public class DocumentIds {

    private final JdbcTemplate jdbc;

    public DocumentIds(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public long nextWriteOffId() {
        return next("write_off");
    }

    public long nextStockCountId() {
        return next("stock_count");
    }

    private long next(String table) {
        Long id = jdbc.queryForObject("SELECT nextval(pg_get_serial_sequence(?, 'id'))", Long.class, table);
        if (id == null) {
            throw new IllegalStateException("no id from sequence of " + table);
        }
        return id;
    }
}
