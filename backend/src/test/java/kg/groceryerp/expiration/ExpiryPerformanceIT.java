package kg.groceryerp.expiration;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import kg.groceryerp.expiration.application.ExpiryService;
import kg.groceryerp.support.ApiClient;
import kg.groceryerp.support.ApiIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * AC-RISK-08: 3 000 товаров и 10 000 активных партий — полный пересчёт ≤ 30 с. Данные вставляются SQL-запросом,
 * потому что проверяется расчёт, а не проведение. Проверяются и чтение риска, и ночной пересчёт с записью событий.
 */
class ExpiryPerformanceIT extends ApiIntegrationTest {

    private static final int PRODUCTS = 3_000;
    private static final int BATCHES = 10_000;
    private static final Duration LIMIT = Duration.ofSeconds(30);

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ExpiryService expiry;

    @Test
    void AC_RISK_08_threeThousandProductsTenThousandBatchesWithinThirtySeconds() throws SQLException {
        var owner = api.registerStore(ApiClient.uniqueLogin("risk08"));
        long store = owner.storeId();
        LocalDate today = LocalDate.ofInstant(clock.instant(), ZoneId.of("Asia/Bishkek"));
        jdbc.update("""
                INSERT INTO product (store_id, code, name, search_name, unit, retail_price, track_expiry, has_movements,
                                     created_at, updated_at)
                SELECT ?, 100000 + g, 'Товар ' || g, 'товар ' || g, 'PCS', 100.00, true, true, now(), now()
                FROM generate_series(1, ?) AS g""", store, PRODUCTS);
        jdbc.update("""
                INSERT INTO batch (store_id, number, product_id, source_type, source_id, received_at, expiry_date,
                                   initial_qty, qty_on_hand, unit_cost)
                SELECT ?, 500000 + g, p.ids[1 + g % ?], 'OPENING_BALANCE', 0, now(), ?::date + (g % 40), 10, 10, 60.0000
                FROM generate_series(1, ?) AS g
                CROSS JOIN (SELECT array_agg(id ORDER BY id) AS ids FROM product WHERE store_id = ?) p""",
                store, PRODUCTS, today.toString(), BATCHES, store);
        jdbc.update("""
                INSERT INTO product_stock (store_id, product_id, qty_on_hand, avg_cost, first_receipt_date, updated_at)
                SELECT b.store_id, b.product_id, sum(b.qty_on_hand), 60.0000, ?::date - 60, now()
                FROM batch b WHERE b.store_id = ? GROUP BY b.store_id, b.product_id""", today.toString(), store);
        // Продажи за окно: по 28 единиц каждого десятого товара 5 дней назад
        jdbc.update("""
                INSERT INTO sale (store_id, number, cashier_id, payment_method, gross_amount, discount_amount,
                                  total_amount, cost_amount, business_date, posted_at)
                VALUES (?, 900001, ?, 'CARD', 0, 0, 0, 0, ?::date - 5, now())""", store, owner.userId(), today.toString());
        jdbc.update("""
                INSERT INTO sale_item (store_id, sale_id, line_no, product_id, product_name, unit, quantity, base_price,
                                       gross_amount, line_discount_amount, receipt_discount_amount, markdown_amount,
                                       total_amount, unit_cost, cost_amount, business_date)
                SELECT ?, s.id, row_number() OVER (ORDER BY p.id), p.id, p.name, 'PCS', 28, 1, 28, 0, 0, 0, 28, 0, 0,
                       s.business_date
                FROM product p CROSS JOIN (SELECT id, business_date FROM sale WHERE store_id = ? AND number = 900001) s
                WHERE p.store_id = ? AND p.code % 10 = 0""", store, store, store);
        analyze("product", "batch", "product_stock", "sale", "sale_item");

        long started = System.nanoTime();
        var response = api.get("/api/v1/expiry/risk", owner.accessToken());
        Duration read = Duration.ofNanos(System.nanoTime() - started);
        assertThat(response.status()).isEqualTo(200);
        assertThat(response.body().path("batches").size()).isEqualTo(BATCHES);
        assertThat(read).as("GET /expiry/risk").isLessThanOrEqualTo(LIMIT);

        started = System.nanoTime();
        expiry.nightly();
        Duration nightly = Duration.ofNanos(System.nanoTime() - started);
        assertThat(nightly).as("nightly").isLessThanOrEqualTo(LIMIT);
        assertThat(jdbc.queryForObject("select count(*) from batch_risk_event where store_id = ?", Integer.class, store))
                .isPositive();
    }

    /** ANALYZE — от владельца схемы: роль приложения не владеет таблицами (как в ReportPerformanceIT). */
    private static void analyze(String... tables) throws SQLException {
        try (Connection owner = DriverManager.getConnection(POSTGRES.getJdbcUrl(), OWNER_USER, OWNER_PASSWORD);
             Statement statement = owner.createStatement()) {
            for (String table : tables) {
                statement.execute("ANALYZE " + table);
            }
        }
    }
}
