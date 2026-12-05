package kg.groceryerp.shared.sequence;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Номера документов и партий по порядку внутри магазина (FR-065). Строка счётчика остаётся
 * заблокированной до конца транзакции: номер не повторяется, а при откате не пропадает.
 * Брать номер после блокировок остатков, чтобы порядок блокировок совпадал во всех процессах.
 */
@Service
public class DocumentSequence {

    public static final String PURCHASE = "PURCHASE";
    public static final String BATCH = "BATCH";
    public static final String WRITE_OFF = "WRITE_OFF";
    public static final String STOCK_COUNT = "STOCK_COUNT";
    public static final String PRODUCT_IMPORT = "PRODUCT_IMPORT";
    public static final String SALE = "SALE";
    public static final String RETURN = "RETURN";
    public static final String PURCHASE_ORDER = "PURCHASE_ORDER";

    private final JdbcTemplate jdbc;

    public DocumentSequence(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public long next(long storeId, String kind) {
        Long value = jdbc.queryForObject("""
                INSERT INTO document_sequence (store_id, kind, last_value) VALUES (?, ?, 1)
                ON CONFLICT (store_id, kind) DO UPDATE SET last_value = document_sequence.last_value + 1
                RETURNING last_value""", Long.class, storeId, kind);
        if (value == null) {
            throw new IllegalStateException("document_sequence returned no value");
        }
        return value;
    }
}
