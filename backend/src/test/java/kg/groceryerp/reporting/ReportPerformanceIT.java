package kg.groceryerp.reporting;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import kg.groceryerp.support.ApiClient;
import kg.groceryerp.support.ApiIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * AC-REP-05: 9 000 чеков (27 000 строк) за месяц — каждый отчёт за месяц ≤ 3 с. Данные вставляются SQL-запросом,
 * потому что проверяется чтение, а не проведение. Сводные таблицы не нужны, пока этот тест проходит (D-060).
 */
class ReportPerformanceIT extends ApiIntegrationTest {

    private static final int SALES = 9_000;
    private static final Duration LIMIT = Duration.ofSeconds(3);

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void AC_REP_05_monthWithNineThousandSalesIsReportedWithinThreeSeconds() throws SQLException {
        var owner = api.registerStore(ApiClient.uniqueLogin("rep05"));
        String token = owner.accessToken();
        long category = api.post("/api/v1/categories", token, Map.of("name", "Бакалея")).body().path("id").asLong();
        List<Long> products = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            var created = api.post("/api/v1/products", token, Map.of("name", "Товар " + i, "unit", "PCS",
                    "retailPrice", "100.00", "categoryId", category));
            products.add(created.body().path("id").asLong());
        }
        LocalDate monthStart = LocalDate.ofInstant(clock.instant(), ZoneId.of("Asia/Bishkek")).minusMonths(1)
                .withDayOfMonth(1);
        jdbc.update("""
                INSERT INTO sale (store_id, number, cashier_id, payment_method, gross_amount, discount_amount,
                                  total_amount, cost_amount, business_date, posted_at)
                SELECT ?, g, ?, CASE WHEN g % 3 = 0 THEN 'TRANSFER' ELSE 'CARD' END, 300.00, 0, 300.00, 180.00,
                       ?::date + (g % 28), (?::date + (g % 28))::timestamp AT TIME ZONE 'Asia/Bishkek' + interval '10 hours'
                FROM generate_series(1, ?) AS g""",
                owner.storeId(), owner.userId(), monthStart.toString(), monthStart.toString(), SALES);
        jdbc.update("""
                INSERT INTO sale_item (store_id, sale_id, line_no, product_id, product_name, unit, quantity, base_price,
                                       gross_amount, line_discount_amount, receipt_discount_amount, markdown_amount,
                                       total_amount, unit_cost, cost_amount, business_date)
                SELECT s.store_id, s.id, k, p.ids[1 + (s.number * k) % 30], 'Товар', 'PCS', 1, 100.00, 100.00, 0, 0, 0,
                       100.00, 60.0000, 60.00, s.business_date
                FROM sale s CROSS JOIN generate_series(1, 3) AS k CROSS JOIN (SELECT CAST(? AS bigint[]) AS ids) p
                WHERE s.store_id = ?""",
                products.toArray(Long[]::new), owner.storeId());
        analyze("sale", "sale_item");

        String period = "from=" + monthStart + "&to=" + monthStart.plusMonths(1).minusDays(1);
        for (String path : List.of("/api/v1/reports/sales?groupBy=DAY&", "/api/v1/reports/sales?groupBy=PRODUCT&",
                "/api/v1/reports/sales?groupBy=CATEGORY&", "/api/v1/reports/gross-profit?groupBy=CASHIER&",
                "/api/v1/reports/discounts?groupBy=DAY&", "/api/v1/reports/pnl?", "/api/v1/reports/margin?",
                "/api/v1/reports/sales/export?groupBy=PRODUCT&")) {
            long started = System.nanoTime();
            var response = api.get(path + period, token);
            Duration elapsed = Duration.ofNanos(System.nanoTime() - started);
            assertThat(response.status()).as(path + " " + response.raw()).isEqualTo(200);
            assertThat(elapsed).as(path).isLessThanOrEqualTo(LIMIT);
        }
        var totals = api.get("/api/v1/reports/sales?" + period, token).body().path("totals");
        assertThat(totals.path("saleCount").asLong()).isEqualTo(SALES);
        assertThat(totals.path("salesRevenue").asString()).isEqualTo("2700000.00");
        assertThat(totals.path("grossProfit").asString()).isEqualTo("1080000.00");
    }

    /**
     * Статистика после массовой вставки, как её собрал бы autovacuum. ANALYZE — от владельца схемы: роль приложения
     * не владеет таблицами, и PostgreSQL молча пропускает для неё ANALYZE. Без статистики план зависел от того,
     * успел ли autovacuum, и отчёт по кассирам в CI выбирал вложенный цикл (19 с).
     */
    private static void analyze(String... tables) throws SQLException {
        try (Connection owner = DriverManager.getConnection(POSTGRES.getJdbcUrl(), OWNER_USER, OWNER_PASSWORD);
             Statement statement = owner.createStatement()) {
            for (String table : tables) {
                statement.execute("ANALYZE " + table);
            }
        }
    }
}
