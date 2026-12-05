package kg.groceryerp.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import kg.groceryerp.support.ApiClient;
import kg.groceryerp.support.ApiIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * NFR-021: каждый документ проводится одной транзакцией. Отказ внедряется на последнем шаге проведения —
 * триггер владельца БД обрывает запись события аудита этого магазина. Тогда не должно остаться ничего:
 * ни документа, ни движений, ни изменения остатков, ни ключа идемпотентности; повтор после снятия отказа
 * проводит документ один раз.
 */
class DocumentAtomicityIT extends ApiIntegrationTest {

    @Autowired
    JdbcTemplate jdbc;

    private static Map<String, String> key(String value) {
        return Map.of("Idempotency-Key", value);
    }

    /** Отказ при записи события {@code eventType} в журнал аудита магазина; снимается в {@code close()}. */
    private static AutoCloseable failOn(long storeId, String eventType) throws SQLException {
        Connection owner = DriverManager.getConnection(POSTGRES.getJdbcUrl(), OWNER_USER, OWNER_PASSWORD);
        owner.createStatement().execute("""
                create or replace function fault_injection() returns trigger language plpgsql as $$
                begin
                  if new.store_id = %d and new.event_type = '%s' then
                    raise exception 'fault injection: %s';
                  end if;
                  return new;
                end $$;
                create trigger fault_injection before insert on audit_log
                  for each row execute function fault_injection();
                """.formatted(storeId, eventType, eventType));
        return () -> {
            try (owner) {
                owner.createStatement().execute("drop trigger fault_injection on audit_log; drop function fault_injection()");
            }
        };
    }

    private Map<String, Long> snapshot(long storeId) {
        return Map.of(
                "sale", count("sale", storeId),
                "purchase_posted", jdbc.queryForObject(
                        "select count(*) from purchase where store_id = ? and status = 'POSTED'", Long.class, storeId),
                "write_off", count("write_off", storeId),
                "customer_return", count("customer_return", storeId),
                "stock_movement", count("stock_movement", storeId),
                "idempotency_key", count("idempotency_key", storeId),
                "batch", count("batch", storeId));
    }

    private long count(String table, long storeId) {
        return jdbc.queryForObject("select count(*) from " + table + " where store_id = ?", Long.class, storeId);
    }

    private BigDecimal stock(long storeId, long productId) {
        return jdbc.queryForObject("select coalesce(sum(qty_on_hand), 0) from batch where store_id = ? and product_id = ?",
                BigDecimal.class, storeId, productId);
    }

    @Test
    void NFR_021_failureOnTheLastStepLeavesNoPartOfAnyDocument() throws Exception {
        var owner = api.registerStore(ApiClient.uniqueLogin("atomic"));
        String token = owner.accessToken();
        long store = owner.storeId();
        long product = api.post("/api/v1/products", token, Map.of("name", "Сахар 1 кг", "unit", "PCS",
                "retailPrice", "90.00")).body().path("id").asLong();
        long supplier = api.post("/api/v1/suppliers", token, Map.of("name", "Азия Трейд")).body()
                .path("supplier").path("id").asLong();
        var draft = api.post("/api/v1/purchases", token, Map.of("supplierId", supplier, "lines",
                List.of(Map.of("productId", product, "quantity", "10", "unitCost", "70.0000", "expiryDate", "2099-01-01"))));
        assertThat(draft.status()).as(draft.raw()).isEqualTo(201);
        long purchase = draft.body().path("id").asLong();

        // 1. Приёмка: отказ — ни партии, ни движения, ни статуса «проведена»
        var before = snapshot(store);
        String purchaseKey = UUID.randomUUID().toString();
        try (var fault = failOn(store, "PURCHASE_POSTED")) {
            var failed = api.send("POST", "/api/v1/purchases/" + purchase + "/post", token, Map.of("confirmSuspiciousExpiry", true), key(purchaseKey));
            assertThat(failed.status()).as(failed.raw()).isEqualTo(500);
        }
        assertThat(snapshot(store)).isEqualTo(before);
        var posted = api.send("POST", "/api/v1/purchases/" + purchase + "/post", token, Map.of("confirmSuspiciousExpiry", true), key(purchaseKey));
        assertThat(posted.status()).as(posted.raw()).isEqualTo(200);
        assertThat(stock(store, product)).isEqualByComparingTo("10");
        long batch = posted.body().path("lines").get(0).path("batchId").asLong();

        // 2. Продажа
        before = snapshot(store);
        String saleKey = UUID.randomUUID().toString();
        Map<String, Object> sale = Map.of("lines", List.of(Map.of("productId", product, "quantity", "3",
                "clientUnitPrice", "90.00")), "paymentMethod", "CARD", "clientTotal", "270.00");
        try (var fault = failOn(store, "SALE_POSTED")) {
            var failed = api.send("POST", "/api/v1/sales", token, sale, key(saleKey));
            assertThat(failed.status()).as(failed.raw()).isEqualTo(500);
        }
        assertThat(snapshot(store)).isEqualTo(before);
        assertThat(stock(store, product)).isEqualByComparingTo("10");
        var sold = api.send("POST", "/api/v1/sales", token, sale, key(saleKey));
        assertThat(sold.status()).as(sold.raw()).isEqualTo(201);
        assertThat(sold.body().path("number").asLong()).isEqualTo(1L);
        assertThat(stock(store, product)).isEqualByComparingTo("7");

        // 3. Возврат
        long saleItem = jdbc.queryForObject("select id from sale_item where sale_id = ?", Long.class,
                sold.body().path("id").asLong());
        before = snapshot(store);
        Map<String, Object> customerReturn = Map.of("saleId", sold.body().path("id").asLong(), "lines",
                List.of(Map.of("saleItemId", saleItem, "quantity", "1", "condition", "SALEABLE")));
        String returnKey = UUID.randomUUID().toString();
        try (var fault = failOn(store, "RETURN_POSTED")) {
            var failed = api.send("POST", "/api/v1/returns", token, customerReturn, key(returnKey));
            assertThat(failed.status()).as(failed.raw()).isEqualTo(500);
        }
        assertThat(snapshot(store)).isEqualTo(before);
        assertThat(api.send("POST", "/api/v1/returns", token, customerReturn, key(returnKey)).status()).isEqualTo(201);
        assertThat(stock(store, product)).isEqualByComparingTo("8");

        // 4. Списание
        before = snapshot(store);
        Map<String, Object> writeOff = Map.of("lines", List.of(Map.of("batchId", batch, "quantity", "2",
                "reason", "DAMAGED")));
        String writeOffKey = UUID.randomUUID().toString();
        try (var fault = failOn(store, "WRITE_OFF_POSTED")) {
            var failed = api.send("POST", "/api/v1/write-offs", token, writeOff, key(writeOffKey));
            assertThat(failed.status()).as(failed.raw()).isEqualTo(500);
        }
        assertThat(snapshot(store)).isEqualTo(before);
        assertThat(api.send("POST", "/api/v1/write-offs", token, writeOff, key(writeOffKey)).status()).isEqualTo(201);
        assertThat(stock(store, product)).isEqualByComparingTo("6");

        // Остаток товара равен сумме движений (DIR-001) и после всех отказов
        assertThat(jdbc.queryForObject("select coalesce(sum(qty_delta), 0) from stock_movement where store_id = ? "
                + "and product_id = ?", BigDecimal.class, store, product)).isEqualByComparingTo("6");
        assertThat(jdbc.queryForObject("select qty_on_hand from product_stock where store_id = ? and product_id = ?",
                BigDecimal.class, store, product)).isEqualByComparingTo("6");
    }
}
