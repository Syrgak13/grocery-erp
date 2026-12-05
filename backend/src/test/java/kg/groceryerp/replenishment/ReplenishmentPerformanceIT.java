package kg.groceryerp.replenishment;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import kg.groceryerp.support.ApiClient;
import kg.groceryerp.support.ApiIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * AC-REPL-08: рекомендации по 3 000 товаров (10 000 партий, продажи, поставщики, открытые заказы) — не дольше 5 с.
 * Данные вставляются SQL-запросом, как в ExpiryPerformanceIT.
 */
class ReplenishmentPerformanceIT extends ApiIntegrationTest {

    private static final int PRODUCTS = 3_000;
    private static final int BATCHES = 10_000;
    private static final Duration LIMIT = Duration.ofSeconds(5);

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void AC_REPL_08_threeThousandProductsWithinFiveSeconds() throws SQLException {
        var owner = api.registerStore(ApiClient.uniqueLogin("repl08"));
        long store = owner.storeId();
        String today = LocalDate.ofInstant(clock.instant(), ZoneId.of("Asia/Bishkek")).toString();
        for (int i = 1; i <= 10; i++) {
            assertThat(api.post("/api/v1/suppliers", owner.accessToken(), java.util.Map.of("name", "Поставщик " + i,
                    "leadTimeDays", i % 4)).status()).isEqualTo(201);
        }
        jdbc.update("""
                INSERT INTO product (store_id, code, name, search_name, unit, retail_price, track_expiry, has_movements,
                                     shelf_life_days, preferred_supplier_id, created_at, updated_at)
                SELECT ?, 100000 + g, 'Товар ' || g, 'товар ' || g, 'PCS', 100.00, true, true, 10 + g % 20,
                       CASE WHEN g % 3 = 0 THEN NULL ELSE s.ids[1 + g % 10] END, now(), now()
                FROM generate_series(1, ?) AS g
                CROSS JOIN (SELECT array_agg(id ORDER BY id) AS ids FROM supplier WHERE store_id = ?) s""",
                store, PRODUCTS, store);
        jdbc.update("""
                INSERT INTO product_supplier (store_id, product_id, supplier_id, lead_time_days, last_purchase_price,
                                              last_purchase_at)
                SELECT p.store_id, p.id, p.preferred_supplier_id, CASE WHEN p.code % 5 = 0 THEN 1 END, 60.0000, now()
                FROM product p WHERE p.store_id = ? AND p.preferred_supplier_id IS NOT NULL""", store);
        jdbc.update("""
                INSERT INTO batch (store_id, number, product_id, source_type, source_id, received_at, expiry_date,
                                   initial_qty, qty_on_hand, unit_cost)
                SELECT ?, 500000 + g, p.ids[1 + g % ?], 'OPENING_BALANCE', 0, now(), ?::date + (g % 40), 10, 10, 60.0000
                FROM generate_series(1, ?) AS g
                CROSS JOIN (SELECT array_agg(id ORDER BY id) AS ids FROM product WHERE store_id = ?) p""",
                store, PRODUCTS, today, BATCHES, store);
        jdbc.update("""
                INSERT INTO product_stock (store_id, product_id, qty_on_hand, avg_cost, first_receipt_date, updated_at)
                SELECT b.store_id, b.product_id, sum(b.qty_on_hand), 60.0000, ?::date - 60, now()
                FROM batch b WHERE b.store_id = ? GROUP BY b.store_id, b.product_id""", today, store);
        jdbc.update("""
                INSERT INTO sale (store_id, number, cashier_id, payment_method, gross_amount, discount_amount,
                                  total_amount, cost_amount, business_date, posted_at)
                VALUES (?, 900001, ?, 'CARD', 0, 0, 0, 0, ?::date - 5, now())""", store, owner.userId(), today);
        jdbc.update("""
                INSERT INTO sale_item (store_id, sale_id, line_no, product_id, product_name, unit, quantity, base_price,
                                       gross_amount, line_discount_amount, receipt_discount_amount, markdown_amount,
                                       total_amount, unit_cost, cost_amount, business_date)
                SELECT ?, s.id, row_number() OVER (ORDER BY p.id), p.id, p.name, 'PCS', 28 * (1 + p.code % 7), 1, 28,
                       0, 0, 0, 28, 0, 0, s.business_date
                FROM product p CROSS JOIN (SELECT id, business_date FROM sale WHERE store_id = ? AND number = 900001) s
                WHERE p.store_id = ?""", store, store, store);
        // Открытые заказы: по одному на поставщика, строки на каждый десятый товар
        jdbc.update("""
                INSERT INTO purchase_order (store_id, number, supplier_id, status, expected_date, created_by, created_at,
                                            updated_at, ordered_at, ordered_by)
                SELECT ?, row_number() OVER (ORDER BY s.id), s.id, 'ORDERED', ?::date + 1, ?, now(), now(), now(), ?
                FROM supplier s WHERE s.store_id = ?""", store, today, owner.userId(), owner.userId(), store);
        jdbc.update("""
                INSERT INTO purchase_order_item (store_id, purchase_order_id, line_no, product_id, ordered_qty)
                SELECT p.store_id, o.id, row_number() OVER (PARTITION BY o.id ORDER BY p.id), p.id, 20
                FROM product p JOIN purchase_order o ON o.store_id = p.store_id AND o.supplier_id = p.preferred_supplier_id
                WHERE p.store_id = ? AND p.code % 10 = 0""", store);
        analyze("product", "product_supplier", "batch", "product_stock", "sale", "sale_item", "purchase_order",
                "purchase_order_item");

        long started = System.nanoTime();
        var response = api.get("/api/v1/replenishment/recommendations", owner.accessToken());
        Duration took = Duration.ofNanos(System.nanoTime() - started);
        assertThat(response.status()).as(response.raw()).isEqualTo(200);
        assertThat(response.body().path("total").asInt()).isPositive();
        assertThat(took).as("GET /replenishment/recommendations").isLessThanOrEqualTo(LIMIT);

        started = System.nanoTime();
        assertThat(api.get("/api/v1/replenishment/summary", owner.accessToken()).status()).isEqualTo(200);
        assertThat(Duration.ofNanos(System.nanoTime() - started)).as("summary").isLessThanOrEqualTo(LIMIT);
    }

    private static void analyze(String... tables) throws SQLException {
        try (Connection owner = DriverManager.getConnection(POSTGRES.getJdbcUrl(), OWNER_USER, OWNER_PASSWORD);
             Statement statement = owner.createStatement()) {
            for (String table : tables) {
                statement.execute("ANALYZE " + table);
            }
        }
    }
}
