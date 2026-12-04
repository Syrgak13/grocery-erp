package kg.groceryerp.reporting;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import kg.groceryerp.support.ApiClient;
import kg.groceryerp.support.ApiIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/**
 * Финансовые отчёты (Sprint 6): эталон AC-REP-01, AC-REP-02, 06, 07, 08, 10; AC-DISC-08; AC-WO-06; P&L с потерями
 * и расходами (FR-153, D-060); период (REPORT_PERIOD_TOO_LONG); изоляция магазинов; панель = отчёт (AC-DASH-01).
 * Возвратов в эталоне пока нет: они появятся в Sprint 7, колонка «возвраты» равна 0.
 */
class ReportIT extends ApiIntegrationTest {

    private static final ZoneId BISHKEK = ZoneId.of("Asia/Bishkek");

    @Autowired
    JdbcTemplate jdbc;

    private LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), BISHKEK);
    }

    private static Map<String, String> key() {
        return Map.of("Idempotency-Key", UUID.randomUUID().toString());
    }

    private long product(String token, String name, String price) {
        var response = api.post("/api/v1/products", token, Map.of("name", name, "unit", "PCS", "retailPrice", price,
                "trackExpiry", true));
        assertThat(response.status()).as(response.raw()).isEqualTo(201);
        return response.body().path("id").asLong();
    }

    private long receive(String token, long productId, String qty, String cost) {
        Map<String, Object> line = Map.of("productId", productId, "quantity", qty, "unitCost", cost,
                "expiryDate", today().plusDays(60).toString());
        long id = api.post("/api/v1/purchases", token, Map.of("lines", List.of(line))).body().path("id").asLong();
        var posted = api.send("POST", "/api/v1/purchases/" + id + "/post", token, Map.of("confirmSuspiciousExpiry", true),
                key());
        assertThat(posted.status()).as(posted.raw()).isEqualTo(200);
        return posted.body().path("lines").get(0).path("batchId").asLong();
    }

    private static Map<String, Object> line(long productId, String qty, String price) {
        return new HashMap<>(Map.of("productId", productId, "quantity", qty, "clientUnitPrice", price));
    }

    private static Map<String, Object> discounted(long productId, String qty, String price, String type, String value) {
        Map<String, Object> line = line(productId, qty, price);
        line.put("discount", Map.of("type", type, "value", value));
        return line;
    }

    private JsonNode sell(String token, String total, String payment, String receiptPct, List<Map<String, Object>> lines) {
        Map<String, Object> body = new HashMap<>(Map.of("lines", lines, "paymentMethod", payment, "clientTotal", total));
        if (payment.equals("CASH")) {
            body.put("cashReceived", total);
        }
        if (receiptPct != null) {
            body.put("receiptDiscountPct", receiptPct);
        }
        var response = api.send("POST", "/api/v1/sales", token, body, key());
        assertThat(response.status()).as(response.raw()).isEqualTo(201);
        assertThat(response.body().path("totalAmount").asString()).isEqualTo(total);
        return response.body();
    }

    private JsonNode report(String token, String path) {
        var response = api.get(path, token);
        assertThat(response.status()).as(response.raw()).isEqualTo(200);
        return response.body();
    }

    private static JsonNode row(JsonNode report, String key) {
        for (JsonNode row : report.path("rows")) {
            if (row.path("key").asString().equals(key)) {
                return row;
            }
        }
        throw new AssertionError("Нет строки " + key + " в " + report);
    }

    /** Эталонный набор AC-REP-01: 10 продаж, скидки на строку и на чек, 2 приёмки товара A по разным ценам. */
    private record Reference(ApiClient.Session owner, long milk, long bread) {
    }

    private Reference reference(String login) {
        var owner = api.registerStore(ApiClient.uniqueLogin(login));
        String token = owner.accessToken();
        long milk = product(token, "Молоко", "80.00");
        long bread = product(token, "Хлеб", "30.00");
        receive(token, milk, "10", "50.0000");
        receive(token, bread, "20", "18.0000");
        sell(token, "160.00", "CASH", null, List.of(line(milk, "2", "80.00")));                       // себест. 100,00
        sell(token, "72.00", "CARD", null, List.of(discounted(milk, "1", "80.00", "PERCENT", "10")));  // 50,00
        receive(token, milk, "10", "56.0000");          // средняя (7 × 50 + 10 × 56) / 17 = 53,5294
        sell(token, "240.00", "CARD", null, List.of(line(milk, "3", "80.00")));                       // 160,59
        sell(token, "135.00", "TRANSFER", "10", List.of(line(bread, "5", "30.00")));                  // 90,00
        sell(token, "135.00", "CASH", null, List.of(line(milk, "1", "80.00"),
                discounted(bread, "2", "30.00", "AMOUNT", "5")));                                     // 53,53 + 36,00
        for (int i = 0; i < 5; i++) {
            sell(token, "30.00", "CARD", null, List.of(line(bread, "1", "30.00")));                   // 18,00
        }
        return new Reference(owner, milk, bread);
    }

    @Test
    void AC_REP_01_referenceSetMatchesHandCalculation() {
        var ref = reference("rep01");
        String token = ref.owner().accessToken();
        JsonNode sales = report(token, "/api/v1/reports/sales?groupBy=PRODUCT");
        JsonNode totals = sales.path("totals");
        assertThat(totals.path("saleCount").asLong()).isEqualTo(10);
        assertThat(totals.path("grossSales").asString()).isEqualTo("920.00");
        assertThat(totals.path("lineDiscounts").asString()).isEqualTo("13.00");
        assertThat(totals.path("receiptDiscounts").asString()).isEqualTo("15.00");
        assertThat(totals.path("discounts").asString()).isEqualTo("28.00");
        assertThat(totals.path("salesRevenue").asString()).isEqualTo("892.00");
        assertThat(totals.path("returns").asString()).isEqualTo("0.00");
        assertThat(totals.path("netRevenue").asString()).isEqualTo("892.00");
        assertThat(totals.path("averageCheck").asString()).isEqualTo("89.20");
        assertThat(totals.path("costOfSales").asString()).isEqualTo("580.12");
        assertThat(totals.path("grossProfit").asString()).isEqualTo("311.88");
        assertThat(totals.path("grossMarginPct").asString()).isEqualTo("34.96");

        JsonNode milk = row(sales, Long.toString(ref.milk()));
        assertThat(milk.path("label").asString()).isEqualTo("Молоко");
        assertThat(milk.path("saleCount").asLong()).isEqualTo(4);
        assertThat(milk.path("quantity").asString()).isEqualTo("7.000");
        assertThat(milk.path("salesRevenue").asString()).isEqualTo("552.00");
        assertThat(milk.path("costOfSales").asString()).isEqualTo("364.12");
        JsonNode bread = row(sales, Long.toString(ref.bread()));
        assertThat(bread.path("saleCount").asLong()).isEqualTo(7);
        assertThat(bread.path("quantity").asString()).isEqualTo("12.000");
        assertThat(bread.path("salesRevenue").asString()).isEqualTo("340.00");
        assertThat(bread.path("costOfSales").asString()).isEqualTo("216.00");

        JsonNode byPayment = report(token, "/api/v1/reports/sales?groupBy=PAYMENT_METHOD");
        assertThat(row(byPayment, "CASH").path("salesRevenue").asString()).isEqualTo("295.00");
        assertThat(row(byPayment, "CASH").path("saleCount").asLong()).isEqualTo(2);
        assertThat(row(byPayment, "CARD").path("salesRevenue").asString()).isEqualTo("462.00");
        assertThat(row(byPayment, "TRANSFER").path("salesRevenue").asString()).isEqualTo("135.00");

        JsonNode byDay = report(token, "/api/v1/reports/gross-profit?groupBy=DAY");
        assertThat(byDay.path("rows").size()).isEqualTo(1);
        assertThat(row(byDay, today().toString()).path("grossProfit").asString()).isEqualTo("311.88");

        JsonNode byCashier = report(token, "/api/v1/reports/sales?groupBy=CASHIER");
        assertThat(row(byCashier, Long.toString(ref.owner().userId())).path("label").asString())
                .startsWith("Владелец");

        JsonNode byCategory = report(token, "/api/v1/reports/sales?groupBy=CATEGORY");
        assertThat(row(byCategory, "0").path("salesRevenue").asString()).isEqualTo("892.00");
        assertThat(row(byCategory, "0").path("label").isNull()).isTrue();
    }

    /** Возврат по номеру чека и строке: SALEABLE или DAMAGED. */
    private JsonNode giveBack(String token, long storeId, long saleNumber, long productId, String qty, String condition) {
        long saleId = jdbc.queryForObject("select id from sale where store_id = ? and number = ?", Long.class, storeId,
                saleNumber);
        long itemId = jdbc.queryForObject("select id from sale_item where sale_id = ? and product_id = ?", Long.class,
                saleId, productId);
        var response = api.send("POST", "/api/v1/returns", token, Map.of("saleId", saleId, "lines",
                List.of(Map.of("saleItemId", itemId, "quantity", qty, "condition", condition))), key());
        assertThat(response.status()).as(response.raw()).isEqualTo(201);
        return response.body();
    }

    /**
     * AC-REP-01 с двумя возвратами (AC-RET-08, AC-DISC-08): молоко из чека 2 (72,00 со скидкой 8,00, себест. 50,00)
     * годным и 2 хлеба из чека 4 (135,00 за 5 шт со скидкой чека 15,00, себест. 90,00) браком.
     */
    @Test
    void AC_REP_01_AC_RET_08_referenceWithTwoReturns() {
        var ref = reference("rep01ret");
        String token = ref.owner().accessToken();
        long storeId = ref.owner().storeId();
        assertThat(giveBack(token, storeId, 2, ref.milk(), "1", "SALEABLE").path("refundAmount").asString())
                .isEqualTo("72.00");
        assertThat(giveBack(token, storeId, 4, ref.bread(), "2", "DAMAGED").path("refundAmount").asString())
                .isEqualTo("54.00");

        JsonNode sales = report(token, "/api/v1/reports/sales?groupBy=PRODUCT");
        JsonNode totals = sales.path("totals");
        assertThat(totals.path("saleCount").asLong()).isEqualTo(10);
        assertThat(totals.path("salesRevenue").asString()).isEqualTo("892.00");
        assertThat(totals.path("returnCount").asLong()).isEqualTo(2);
        assertThat(totals.path("returns").asString()).isEqualTo("126.00");
        assertThat(totals.path("netRevenue").asString()).isEqualTo("766.00");
        assertThat(totals.path("costOfSales").asString()).isEqualTo("494.12");     // 580,12 − 50,00 − 36,00
        assertThat(totals.path("grossProfit").asString()).isEqualTo("271.88");
        assertThat(totals.path("grossMarginPct").asString()).isEqualTo("35.49");
        assertThat(totals.path("averageCheck").asString()).isEqualTo("89.20");     // средний чек — по продажам
        JsonNode milk = row(sales, Long.toString(ref.milk()));
        assertThat(milk.path("quantity").asString()).isEqualTo("6.000");
        assertThat(milk.path("returns").asString()).isEqualTo("72.00");
        assertThat(milk.path("costOfSales").asString()).isEqualTo("314.12");
        JsonNode bread = row(sales, Long.toString(ref.bread()));
        assertThat(bread.path("quantity").asString()).isEqualTo("10.000");
        assertThat(bread.path("netRevenue").asString()).isEqualTo("286.00");

        JsonNode byPayment = report(token, "/api/v1/reports/sales?groupBy=PAYMENT_METHOD");
        assertThat(row(byPayment, "CARD").path("returns").asString()).isEqualTo("72.00");
        assertThat(row(byPayment, "TRANSFER").path("returns").asString()).isEqualTo("54.00");
        assertThat(row(byPayment, "CASH").path("returns").asString()).isEqualTo("0.00");
        JsonNode byCashier = report(token, "/api/v1/reports/sales?groupBy=CASHIER");
        assertThat(row(byCashier, Long.toString(ref.owner().userId())).path("returns").asString()).isEqualTo("126.00");

        // AC-DISC-08: скидки за вычетом скидок возвращённых позиций — 28,00 − 8,00 − 6,00
        JsonNode discounts = report(token, "/api/v1/reports/discounts?groupBy=DAY").path("totals");
        assertThat(discounts.path("discounts").asString()).isEqualTo("28.00");
        assertThat(discounts.path("returnedDiscounts").asString()).isEqualTo("14.00");
        assertThat(discounts.path("netDiscounts").asString()).isEqualTo("14.00");

        // P&L: брак списан по средней 18,0000 → потери 36,00 (ALGORITHMS §9.3)
        JsonNode pnl = report(token, "/api/v1/reports/pnl");
        assertThat(pnl.path("returns").asString()).isEqualTo("126.00");
        assertThat(pnl.path("netRevenue").asString()).isEqualTo("766.00");
        assertThat(pnl.path("losses").path("writeOffs").asString()).isEqualTo("36.00");
        assertThat(pnl.path("operatingProfit").asString()).isEqualTo("235.88");
        assertThat(report(token, "/api/v1/dashboard/owner").path("today").path("returns").asString())
                .isEqualTo("126.00");
        String csv = new String(api.get("/api/v1/reports/sales/export?format=csv&groupBy=PRODUCT", token).raw());
        assertThat(csv).contains("126,00").contains("766,00");
    }

    /** BR-096: возврат на следующий день уменьшает выручку дня возврата, а день продажи не меняется. */
    @Test
    void returnCountsInTheDayOfReturn() {
        var owner = api.registerStore(ApiClient.uniqueLogin("retday"));
        long tea = product(owner.accessToken(), "Чай", "50.00");
        receive(owner.accessToken(), tea, "5", "30.0000");
        sell(owner.accessToken(), "100.00", "CARD", null, List.of(line(tea, "2", "50.00")));
        LocalDate saleDay = today();

        clock.advance(java.time.Duration.ofDays(1));
        var session = api.loginOk(owner.me().path("login").asString(), ApiClient.STRONG_PASSWORD);
        giveBack(session.accessToken(), owner.storeId(), 1, tea, "1", "SALEABLE");
        JsonNode byDay = report(session.accessToken(), "/api/v1/reports/sales?groupBy=DAY&from=" + saleDay + "&to="
                + today());
        assertThat(byDay.path("rows").size()).isEqualTo(2);
        assertThat(row(byDay, saleDay.toString()).path("netRevenue").asString()).isEqualTo("100.00");
        JsonNode returnDay = row(byDay, today().toString());
        assertThat(returnDay.path("saleCount").asLong()).isZero();
        assertThat(returnDay.path("returns").asString()).isEqualTo("50.00");
        assertThat(returnDay.path("netRevenue").asString()).isEqualTo("-50.00");
        assertThat(returnDay.path("costOfSales").asString()).isEqualTo("-30.00");
        assertThat(returnDay.path("averageCheck").isNull()).isTrue();
    }

    @Test
    void AC_REP_02_newReceiptAndPriceChangeDoNotChangePastFigures() {
        var ref = reference("rep02");
        String token = ref.owner().accessToken();
        JsonNode before = report(token, "/api/v1/reports/gross-profit?groupBy=PRODUCT");

        receive(token, ref.milk(), "10", "90.0000");
        JsonNode product = api.get("/api/v1/products/" + ref.milk(), token).body();
        var priced = api.put("/api/v1/products/" + ref.milk(), token, Map.of("name", "Молоко", "unit", "PCS",
                "retailPrice", "100.00", "trackExpiry", true, "version", product.path("version").asLong()));
        assertThat(priced.status()).as(priced.raw()).isEqualTo(200);

        JsonNode after = report(token, "/api/v1/reports/gross-profit?groupBy=PRODUCT");
        assertThat(after.path("rows")).isEqualTo(before.path("rows"));
        assertThat(after.path("totals")).isEqualTo(before.path("totals"));
    }

    @Test
    void AC_REP_06_saleDayIsTheBishkekBusinessDate() {
        String login = ApiClient.uniqueLogin("rep06");
        var owner = api.registerStore(login);
        long water = product(owner.accessToken(), "Вода", "40.00");
        receive(owner.accessToken(), water, "10", "20.0000");

        ZonedDateTime now = ZonedDateTime.ofInstant(clock.instant(), BISHKEK);
        ZonedDateTime lateEvening = now.with(LocalTime.of(23, 30));
        if (!lateEvening.isAfter(now)) {
            lateEvening = lateEvening.plusDays(1);
        }
        clock.advance(Duration.between(now, lateEvening));
        LocalDate day = today();
        sell(api.loginOk(login, ApiClient.STRONG_PASSWORD).accessToken(), "40.00", "CARD", null,
                List.of(line(water, "1", "40.00")));
        // 00:30 по Бишкеку следующего дня = 18:30 UTC того же дня: продажа относится к следующему дню
        clock.advance(Duration.ofHours(1));
        String token = api.loginOk(login, ApiClient.STRONG_PASSWORD).accessToken();
        JsonNode second = sell(token, "80.00", "CARD", null, List.of(line(water, "2", "40.00")));
        assertThat(jdbc.queryForObject("select (posted_at at time zone 'UTC')::date from sale where id = ?",
                LocalDate.class, second.path("id").asLong())).isEqualTo(day);

        JsonNode byDay = report(token, "/api/v1/reports/sales?groupBy=DAY&from=" + day + "&to=" + day.plusDays(1));
        assertThat(row(byDay, day.toString()).path("salesRevenue").asString()).isEqualTo("40.00");
        assertThat(row(byDay, day.plusDays(1).toString()).path("salesRevenue").asString()).isEqualTo("80.00");
    }

    @Test
    void AC_REP_10_topTwentyByProfitIsOrderedAndMatchesProductReport() {
        var owner = api.registerStore(ApiClient.uniqueLogin("rep10"));
        String token = owner.accessToken();
        List<Map<String, Object>> lines = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        for (int i = 1; i <= 22; i++) {
            String price = (10 + i) + ".00";
            long id = product(token, "Товар " + i, price);
            receive(token, id, "5", "10.0000");
            lines.add(line(id, "1", price));
            total = total.add(new BigDecimal(price));
        }
        sell(token, total.setScale(2).toPlainString(), "CARD", null, lines);

        JsonNode margin = report(token, "/api/v1/reports/margin");
        JsonNode top = margin.path("topByProfit");
        assertThat(top.size()).isEqualTo(20);
        for (int i = 1; i < top.size(); i++) {
            assertThat(new BigDecimal(top.get(i - 1).path("grossProfit").asString()))
                    .isGreaterThanOrEqualTo(new BigDecimal(top.get(i).path("grossProfit").asString()));
        }
        assertThat(top.get(0).path("label").asString()).isEqualTo("Товар 22");
        assertThat(top.get(0).path("grossProfit").asString()).isEqualTo("22.00");
        assertThat(top.get(0).path("grossMarginPct").asString()).isEqualTo("68.75");
        JsonNode products = report(token, "/api/v1/reports/gross-profit?groupBy=PRODUCT");
        for (JsonNode item : top) {
            assertThat(row(products, item.path("key").asString())).isEqualTo(item);
        }
        assertThat(margin.path("topByRevenue").get(0).path("label").asString()).isEqualTo("Товар 22");
        assertThat(margin.path("products").size()).isEqualTo(22);
    }

    @Test
    void AC_DISC_08_discountReportEqualsSumOfReceiptDiscounts() {
        var ref = reference("disc08");
        String token = ref.owner().accessToken();
        JsonNode report = report(token, "/api/v1/reports/discounts?groupBy=CASHIER");
        BigDecimal posted = jdbc.queryForObject("select sum(discount_amount) from sale where store_id = ?",
                BigDecimal.class, ref.owner().storeId());
        assertThat(new BigDecimal(report.path("totals").path("discounts").asString())).isEqualByComparingTo(posted);
        assertThat(report.path("totals").path("discounts").asString()).isEqualTo("28.00");
        assertThat(report.path("totals").path("markdown").asString()).isEqualTo("0.00");
        assertThat(api.get("/api/v1/reports/discounts?groupBy=PRODUCT", token).code()).isEqualTo("VALIDATION_FORMAT");
    }

    @Test
    void AC_WO_06_and_pnl_lossesWithReversalStockCountAndExpenses() {
        var owner = api.registerStore(ApiClient.uniqueLogin("wo06"));
        String token = owner.accessToken();
        long cheese = product(token, "Сыр", "50.00");
        long batch = receive(token, cheese, "10", "20.0000");
        var damaged = api.send("POST", "/api/v1/write-offs", token,
                Map.of("lines", List.of(Map.of("batchId", batch, "quantity", "2", "reason", "DAMAGED"))), key());
        assertThat(damaged.status()).as(damaged.raw()).isEqualTo(201);
        var spoiled = api.send("POST", "/api/v1/write-offs", token,
                Map.of("lines", List.of(Map.of("batchId", batch, "quantity", "1", "reason", "SPOILED"))), key());
        assertThat(spoiled.status()).as(spoiled.raw()).isEqualTo(201);
        var reversal = api.send("POST", "/api/v1/write-offs/" + spoiled.body().path("id").asLong() + "/reverse", token,
                null, key());
        assertThat(reversal.status()).as(reversal.raw()).isEqualTo(201);
        var shortage = api.send("POST", "/api/v1/stock-adjustments", token,
                Map.of("productId", cheese, "countedQty", "7", "reason", "SHORTAGE"), key());
        assertThat(shortage.status()).as(shortage.raw()).isEqualTo(201);
        sell(token, "100.00", "CARD", null, List.of(line(cheese, "2", "50.00")));
        long rent = api.get("/api/v1/expense-categories", token).body().valueStream()
                .filter(c -> c.path("name").asString().equals("Аренда")).findFirst().orElseThrow().path("id").asLong();
        assertThat(api.post("/api/v1/expenses", token, Map.of("expenseDate", today().toString(), "categoryId", rent,
                "amount", "100.00", "paymentMethod", "TRANSFER")).status()).isEqualTo(201);

        JsonNode byReason = report(token, "/api/v1/reports/write-offs?groupBy=REASON");
        assertThat(row(byReason, "DAMAGED").path("cost").asString()).isEqualTo("40.00");
        assertThat(row(byReason, "SPOILED").path("cost").asString()).isEqualTo("0.00");
        assertThat(byReason.path("totalCost").asString()).isEqualTo("40.00");
        BigDecimal documents = jdbc.queryForObject("""
                select sum(case when kind = 'REVERSAL' then -total_cost else total_cost end) from write_off
                where store_id = ?""", BigDecimal.class, owner.storeId());
        assertThat(new BigDecimal(byReason.path("totalCost").asString())).isEqualByComparingTo(documents);
        JsonNode byProduct = report(token, "/api/v1/reports/write-offs?groupBy=PRODUCT");
        assertThat(row(byProduct, Long.toString(cheese)).path("quantity").asString()).isEqualTo("2.000");

        JsonNode pnl = report(token, "/api/v1/reports/pnl");
        assertThat(pnl.path("salesRevenue").asString()).isEqualTo("100.00");
        assertThat(pnl.path("costOfSales").asString()).isEqualTo("40.00");
        assertThat(pnl.path("grossProfit").asString()).isEqualTo("60.00");
        assertThat(pnl.path("losses").path("writeOffs").asString()).isEqualTo("40.00");
        assertThat(pnl.path("losses").path("stockCountNet").asString()).isEqualTo("20.00");
        assertThat(pnl.path("losses").path("total").asString()).isEqualTo("60.00");
        assertThat(pnl.path("expenses").path("total").asString()).isEqualTo("100.00");
        assertThat(pnl.path("operatingProfit").asString()).isEqualTo("-100.00");
        assertThat(pnl.path("disclaimer").asString())
                .isEqualTo("Управленческий отчёт. Не является бухгалтерской или налоговой отчётностью");
    }

    @Test
    void AC_REP_07_08_csvExportMatchesScreenAndStartsWithDisclaimer() {
        var ref = reference("rep07");
        String token = ref.owner().accessToken();
        var csv = api.get("/api/v1/reports/sales/export?format=csv&groupBy=PRODUCT", token);
        assertThat(csv.status()).as(csv.raw()).isEqualTo(200);
        assertThat(csv.header("Content-Type")).hasValueSatisfying(type -> assertThat(type).startsWith("text/csv"));
        assertThat(csv.header("Content-Disposition")).hasValueSatisfying(d -> assertThat(d).contains("sales_"));
        String text = csv.raw();
        assertThat(text).startsWith("﻿Управленческий отчёт. Не является бухгалтерской или налоговой отчётностью\r\n");
        String[] lines = text.split("\r\n");
        assertThat(lines[2]).startsWith("Товар;Ед.;Кол-во;Чеков;Выручка до скидок;Скидки;Выручка");
        assertThat(lines).contains("Молоко;шт;7;4;560,00;8,00;552,00;0,00;552,00;138,00");
        assertThat(lines[lines.length - 1]).isEqualTo("Итого;;;10;920,00;28,00;892,00;0,00;892,00;89,20");

        for (String name : List.of("gross-profit", "pnl", "margin", "discounts", "write-offs")) {
            var export = api.get("/api/v1/reports/" + name + "/export", token);
            assertThat(export.status()).as(name + " " + export.raw()).isEqualTo(200);
            assertThat(export.raw().getBytes(StandardCharsets.UTF_8)).startsWith((byte) 0xEF, (byte) 0xBB, (byte) 0xBF);
            assertThat(export.raw()).contains("Не является бухгалтерской или налоговой отчётностью");
        }
        assertThat(api.get("/api/v1/reports/pnl/export", token).raw()).contains("Операционная прибыль;311,88");
        assertThat(api.get("/api/v1/reports/sales/export?format=xlsx", token).code()).isEqualTo("VALIDATION_FORMAT");
        assertThat(api.get("/api/v1/reports/unknown/export", token).status()).isEqualTo(404);
    }

    @Test
    void periodIsValidatedAndDefaultsToCurrentMonth() {
        var owner = api.registerStore(ApiClient.uniqueLogin("rep.period"));
        String token = owner.accessToken();
        JsonNode defaults = report(token, "/api/v1/reports/sales");
        assertThat(defaults.path("from").asString()).isEqualTo(today().withDayOfMonth(1).toString());
        assertThat(defaults.path("to").asString()).isEqualTo(today().toString());
        assertThat(defaults.path("groupBy").asString()).isEqualTo("DAY");
        assertThat(defaults.path("totals").path("averageCheck").isNull()).isTrue();
        assertThat(defaults.path("totals").path("grossMarginPct").isNull()).isTrue();

        var tooLong = api.get("/api/v1/reports/pnl?from=2025-01-01&to=2026-01-02", token);
        assertThat(tooLong.status()).isEqualTo(400);
        assertThat(tooLong.code()).isEqualTo("REPORT_PERIOD_TOO_LONG");
        assertThat(report(token, "/api/v1/reports/pnl?from=2025-01-01&to=2026-01-01").path("to").asString())
                .isEqualTo("2026-01-01");
        assertThat(api.get("/api/v1/reports/margin?from=2026-02-01&to=2026-01-01", token).code())
                .isEqualTo("VALIDATION_RANGE");
        assertThat(api.get("/api/v1/reports/sales?groupBy=WEEK", token).status()).isEqualTo(400);
    }

    @Test
    void reportsSeeOnlyTheirOwnStore() {
        var ref = reference("rep.iso");
        var other = api.registerStore(ApiClient.uniqueLogin("rep.iso.other"));
        JsonNode pnl = report(other.accessToken(), "/api/v1/reports/pnl");
        assertThat(pnl.path("salesRevenue").asString()).isEqualTo("0.00");
        assertThat(report(other.accessToken(), "/api/v1/reports/sales?groupBy=PRODUCT").path("rows").size()).isZero();
        assertThat(report(other.accessToken(), "/api/v1/dashboard/owner").path("today").path("saleCount").asLong())
                .isZero();
        assertThat(report(ref.owner().accessToken(), "/api/v1/reports/pnl").path("salesRevenue").asString())
                .isEqualTo("892.00");
    }

    @Test
    void AC_DASH_01_dashboardMatchesSalesReport() {
        var ref = reference("dash01");
        String token = ref.owner().accessToken();
        JsonNode dashboard = report(token, "/api/v1/dashboard/owner");
        JsonNode todayReport = report(token, "/api/v1/reports/sales?from=" + today() + "&to=" + today());
        JsonNode month = report(token, "/api/v1/reports/sales");
        assertThat(dashboard.path("businessDate").asString()).isEqualTo(today().toString());
        assertThat(dashboard.path("today").path("salesRevenue").asString())
                .isEqualTo(todayReport.path("totals").path("salesRevenue").asString()).isEqualTo("892.00");
        assertThat(dashboard.path("today").path("saleCount").asLong()).isEqualTo(10);
        assertThat(dashboard.path("today").path("averageCheck").asString()).isEqualTo("89.20");
        assertThat(dashboard.path("today").path("grossProfit").asString()).isEqualTo("311.88");
        assertThat(dashboard.path("monthToDate").path("salesRevenue").asString())
                .isEqualTo(month.path("totals").path("salesRevenue").asString());
        assertThat(dashboard.path("sameDayLastWeek").path("from").asString()).isEqualTo(today().minusWeeks(1).toString());
        assertThat(dashboard.path("sameDayLastWeek").path("saleCount").asLong()).isZero();
        assertThat(dashboard.path("monthDays").size()).isEqualTo(1);
    }
}
