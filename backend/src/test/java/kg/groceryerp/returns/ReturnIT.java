package kg.groceryerp.returns;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import kg.groceryerp.support.ApiClient;
import kg.groceryerp.support.ApiIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/**
 * Возвраты (Sprint 7): AC-RET-01–04, 06, 07, 09; окно (AC-RET-05) через API; обратный FEFO (D-035);
 * параллельные возвраты одного чека не превышают проданное; квитанция и история по ролям.
 */
class ReturnIT extends ApiIntegrationTest {

    @Autowired
    JdbcTemplate jdbc;

    private LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), ZoneId.of("Asia/Bishkek"));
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

    private long receive(String token, long productId, String qty, String cost, LocalDate expiry) {
        Map<String, Object> line = new HashMap<>(Map.of("productId", productId, "quantity", qty, "unitCost", cost,
                "expiryDate", expiry.toString()));
        long id = api.post("/api/v1/purchases", token, Map.of("lines", List.of(line))).body().path("id").asLong();
        var posted = api.send("POST", "/api/v1/purchases/" + id + "/post", token, Map.of("confirmSuspiciousExpiry", true),
                key());
        assertThat(posted.status()).as(posted.raw()).isEqualTo(200);
        return posted.body().path("lines").get(0).path("batchId").asLong();
    }

    /** Продажа одной строки; {@code discount} — скидка на строку суммой или {@code null}. */
    private JsonNode sell(String token, long productId, String qty, String price, String discount, String total,
                          String payment) {
        Map<String, Object> line = new HashMap<>(Map.of("productId", productId, "quantity", qty, "clientUnitPrice", price));
        if (discount != null) {
            line.put("discount", Map.of("type", "AMOUNT", "value", discount));
        }
        Map<String, Object> body = new HashMap<>(Map.of("lines", List.of(line), "paymentMethod", payment,
                "clientTotal", total));
        if (payment.equals("CASH")) {
            body.put("cashReceived", total);
        }
        var response = api.send("POST", "/api/v1/sales", token, body, key());
        assertThat(response.status()).as(response.raw()).isEqualTo(201);
        return response.body();
    }

    private long itemOf(JsonNode sale) {
        return jdbc.queryForObject("select id from sale_item where sale_id = ? and line_no = 1", Long.class,
                sale.path("id").asLong());
    }

    private static Map<String, Object> request(long saleId, long itemId, String qty, String condition) {
        return Map.of("saleId", saleId, "lines", List.of(Map.of("saleItemId", itemId, "quantity", qty,
                "condition", condition)));
    }

    private ApiClient.Response giveBack(String token, long saleId, long itemId, String qty, String condition) {
        return api.send("POST", "/api/v1/returns", token, request(saleId, itemId, qty, condition), key());
    }

    private BigDecimal batchQty(long batchId) {
        return jdbc.queryForObject("select qty_on_hand from batch where id = ?", BigDecimal.class, batchId);
    }

    private ApiClient.Session relogin(ApiClient.Session session) {
        return api.loginOk(session.me().path("login").asString(), ApiClient.STRONG_PASSWORD);
    }

    @Test
    void AC_RET_03_saleableGoesBackToTheOriginalBatchAtTheSaleUnitCost() {
        var owner = api.registerStore(ApiClient.uniqueLogin("ret03"));
        String token = owner.accessToken();
        long kefir = product(token, "Кефир", "60.00");
        long batch = receive(token, kefir, "5", "40.0000", today().plusDays(20));
        JsonNode sale = sell(token, kefir, "2", "60.00", null, "120.00", "CARD");
        receive(token, kefir, "5", "50.0000", today().plusDays(30));   // средняя (3 × 40 + 5 × 50) / 8 = 46,2500

        var response = giveBack(token, sale.path("id").asLong(), itemOf(sale), "1", "SALEABLE");
        assertThat(response.status()).as(response.raw()).isEqualTo(201);
        JsonNode body = response.body();
        assertThat(body.path("number").asLong()).isEqualTo(1);
        assertThat(body.path("saleNumber").asLong()).isEqualTo(sale.path("number").asLong());
        assertThat(body.path("refundAmount").asString()).isEqualTo("60.00");
        assertThat(body.path("refundMethod").asString()).isEqualTo("CARD");
        assertThat(body.path("costAmount").asString()).isEqualTo("40.00");
        assertThat(body.path("damagedWriteOff").isNull()).isTrue();
        JsonNode line = body.path("lines").get(0);
        assertThat(line.path("forcedDamaged").asBoolean()).isFalse();
        assertThat(line.path("unitCost").asString()).isEqualTo("40.0000");
        assertThat(line.path("parts").get(0).path("batchId").asLong()).isEqualTo(batch);

        assertThat(batchQty(batch)).isEqualByComparingTo("4");
        Map<String, Object> movement = jdbc.queryForMap("select qty_delta, unit_cost, avg_cost_after, doc_type, doc_id"
                + " from stock_movement where batch_id = ? and type = 'CUSTOMER_RETURN'", batch);
        assertThat((BigDecimal) movement.get("qty_delta")).isEqualByComparingTo("1");
        assertThat((BigDecimal) movement.get("unit_cost")).isEqualByComparingTo("40.0000");
        // Средняя пересчитана по BR-001: (8 × 46,25 + 1 × 40) / 9 = 45,5556
        assertThat((BigDecimal) movement.get("avg_cost_after")).isEqualByComparingTo("45.5556");
        assertThat(movement.get("doc_type")).isEqualTo("RETURN");
        assertThat(((Number) movement.get("doc_id")).longValue()).isEqualTo(body.path("id").asLong());
        assertThat(jdbc.queryForObject("select returned_qty from sale_item where sale_id = ?", BigDecimal.class,
                sale.path("id").asLong())).isEqualByComparingTo("1");
        assertThat(jdbc.queryForObject("select returned_amount from sale_item where sale_id = ?", BigDecimal.class,
                sale.path("id").asLong())).isEqualByComparingTo("60.00");
        assertThat(jdbc.queryForObject("select count(*) from audit_log where event_type = 'RETURN_POSTED'"
                + " and entity_id = ?", Long.class, body.path("id").asLong())).isEqualTo(1);
        // Исходная продажа не изменилась (BR-096)
        assertThat(api.get("/api/v1/sales/" + sale.path("id").asLong(), token).body().path("totalAmount").asString())
                .isEqualTo("120.00");
        // Карточка и «что можно вернуть»
        assertThat(api.get("/api/v1/returns/" + body.path("id").asLong(), token).body().path("refundAmount").asString())
                .isEqualTo("60.00");
        JsonNode returnable = api.get("/api/v1/sales/" + sale.path("id").asLong() + "/returnable", token).body();
        assertThat(returnable.path("lines").get(0).path("returnableQty").asString()).isEqualTo("1.000");
        assertThat(returnable.path("previousReturns").size()).isEqualTo(1);
        assertThat(returnable.path("windowDays").asInt()).isEqualTo(14);
        JsonNode byNumber = api.get("/api/v1/sales/returnable?number=" + sale.path("number").asLong(), token).body();
        assertThat(byNumber.path("saleId").asLong()).isEqualTo(sale.path("id").asLong());
    }

    @Test
    void AC_RET_04_damagedCreatesReturnAndWriteOffAndBatchStaysTheSame() {
        var owner = api.registerStore(ApiClient.uniqueLogin("ret04"));
        String token = owner.accessToken();
        long yogurt = product(token, "Йогурт", "50.00");
        long batch = receive(token, yogurt, "4", "30.0000", today().plusDays(10));
        JsonNode sale = sell(token, yogurt, "2", "50.00", null, "100.00", "CASH");
        BigDecimal before = batchQty(batch);

        var response = giveBack(token, sale.path("id").asLong(), itemOf(sale), "1", "DAMAGED");
        assertThat(response.status()).as(response.raw()).isEqualTo(201);
        assertThat(response.body().path("refundMethod").asString()).isEqualTo("CASH");
        assertThat(response.body().path("lines").get(0).path("parts").get(0).path("damaged").asBoolean()).isTrue();
        long writeOffId = response.body().path("damagedWriteOff").path("id").asLong();
        assertThat(batchQty(batch)).isEqualByComparingTo(before);
        assertThat(jdbc.queryForList("select type from stock_movement where batch_id = ? and type in"
                + " ('CUSTOMER_RETURN', 'WRITE_OFF') order by id", String.class, batch))
                .containsExactly("CUSTOMER_RETURN", "WRITE_OFF");
        Map<String, Object> writeOff = jdbc.queryForMap("select kind, customer_return_id, total_cost from write_off"
                + " where id = ?", writeOffId);
        assertThat(writeOff.get("kind")).isEqualTo("RETURN_DAMAGED");
        assertThat(((Number) writeOff.get("customer_return_id")).longValue()).isEqualTo(response.body().path("id").asLong());
        assertThat((BigDecimal) writeOff.get("total_cost")).isEqualByComparingTo("30.00");
        assertThat(jdbc.queryForObject("select reason from write_off_item where write_off_id = ?", String.class,
                writeOffId)).isEqualTo("RETURN_DAMAGED");
        // Брак из возврата отдельно не отменяется: это часть проведённого возврата
        var reverse = api.send("POST", "/api/v1/write-offs/" + writeOffId + "/reverse", token, null, key());
        assertThat(reverse.code()).isEqualTo("DOCUMENT_NOT_POSTED");
    }

    @Test
    void AC_RET_01_02_partialReturnsSplitTheLineTotalAndStopAtSold() {
        var owner = api.registerStore(ApiClient.uniqueLogin("ret02"));
        String token = owner.accessToken();
        long tea = product(token, "Чай", "40.00");
        receive(token, tea, "10", "20.0000", today().plusDays(60));
        JsonNode sale = sell(token, tea, "3", "40.00", "20", "100.00", "TRANSFER");    // 120,00 − 20,00 = 100,00
        long saleId = sale.path("id").asLong();
        long item = itemOf(sale);

        var first = giveBack(token, saleId, item, "1", "SALEABLE");
        assertThat(first.body().path("refundAmount").asString()).isEqualTo("33.33");
        var tooMuch = giveBack(token, saleId, item, "3", "SALEABLE");
        assertThat(tooMuch.status()).isEqualTo(422);
        assertThat(tooMuch.code()).isEqualTo("RETURN_QTY_EXCEEDED");
        assertThat(tooMuch.body().path("params").path("available").asString()).isEqualTo("2");
        assertThat(tooMuch.body().path("errors").get(0).path("field").asString()).isEqualTo("lines[0].quantity");
        assertThat(giveBack(token, saleId, item, "1", "SALEABLE").body().path("refundAmount").asString())
                .isEqualTo("33.33");
        assertThat(giveBack(token, saleId, item, "1", "SALEABLE").body().path("refundAmount").asString())
                .isEqualTo("33.34");
        assertThat(giveBack(token, saleId, item, "1", "SALEABLE").code()).isEqualTo("RETURN_QTY_EXCEEDED");
        assertThat(jdbc.queryForObject("select sum(refund_amount) from customer_return where sale_id = ?",
                BigDecimal.class, saleId)).isEqualByComparingTo("100.00");
        // Доли скидки строки тоже сходятся до копейки (AC-DISC-08)
        assertThat(jdbc.queryForObject("select sum(line_discount_amount) from return_item where sale_item_id = ?",
                BigDecimal.class, item)).isEqualByComparingTo("20.00");
        assertThat(giveBack(token, saleId, item, "0.5", "SALEABLE").code()).isEqualTo("VALIDATION_QUANTITY_SCALE");
    }

    @Test
    void D_035_reverseFefoFillsTheLatestBatchFirst() {
        var owner = api.registerStore(ApiClient.uniqueLogin("ret035"));
        String token = owner.accessToken();
        long cheese = product(token, "Сыр", "100.00");
        long late = receive(token, cheese, "1", "60.0000", today().plusDays(30));
        long early = receive(token, cheese, "2", "60.0000", today().plusDays(5));
        JsonNode sale = sell(token, cheese, "3", "100.00", null, "300.00", "CARD");
        assertThat(batchQty(late)).isEqualByComparingTo("0");

        var response = giveBack(token, sale.path("id").asLong(), itemOf(sale), "2", "SALEABLE");
        assertThat(response.status()).as(response.raw()).isEqualTo(201);
        JsonNode parts = response.body().path("lines").get(0).path("parts");
        assertThat(parts.get(0).path("batchId").asLong()).isEqualTo(late);
        assertThat(parts.get(1).path("batchId").asLong()).isEqualTo(early);
        assertThat(batchQty(late)).isEqualByComparingTo("1");
        assertThat(batchQty(early)).isEqualByComparingTo("1");
        // Опустевшая партия снова в продаже (ALGORITHMS §4.3)
        assertThat(jdbc.queryForObject("select status from batch where id = ?", String.class, late)).isEqualTo("ACTIVE");
    }

    @Test
    void AC_RET_06_staffReturnsOnlyTodaysReceiptsOfAnyCashier() {
        var owner = api.registerStore(ApiClient.uniqueLogin("ret06"));
        var staff = api.createActiveStaff(owner, ApiClient.uniqueLogin("ret06.staff"));
        long water = product(owner.accessToken(), "Вода", "40.00");
        receive(owner.accessToken(), water, "20", "20.0000", today().plusDays(90));
        JsonNode ownerSale = sell(owner.accessToken(), water, "2", "40.00", null, "80.00", "CARD");

        // Чек другого кассира, но сегодняшний — можно
        var today = giveBack(staff.accessToken(), ownerSale.path("id").asLong(), itemOf(ownerSale), "1", "SALEABLE");
        assertThat(today.status()).as(today.raw()).isEqualTo(201);
        assertThat(today.body().has("costAmount")).isFalse();
        assertThat(today.body().path("lines").get(0).has("unitCost")).isFalse();
        assertThat(api.get("/api/v1/returns", staff.accessToken()).body().path("items").size()).isEqualTo(1);

        clock.advance(Duration.ofDays(1));
        staff = relogin(staff);
        var owner2 = relogin(owner);
        var yesterday = giveBack(staff.accessToken(), ownerSale.path("id").asLong(), itemOf(ownerSale), "1", "SALEABLE");
        assertThat(yesterday.status()).isEqualTo(403);
        assertThat(yesterday.code()).isEqualTo("RETURN_REQUIRES_OWNER");
        assertThat(api.get("/api/v1/sales/" + ownerSale.path("id").asLong() + "/returnable", staff.accessToken()).code())
                .isEqualTo("RETURN_REQUIRES_OWNER");
        // Вчерашний возврат сотрудник больше не видит, владелец видит
        assertThat(api.get("/api/v1/returns", staff.accessToken()).body().path("items").size()).isZero();
        assertThat(api.get("/api/v1/returns/" + today.body().path("id").asLong(), staff.accessToken()).status())
                .isEqualTo(404);
        var byOwner = giveBack(owner2.accessToken(), ownerSale.path("id").asLong(), itemOf(ownerSale), "1", "SALEABLE");
        assertThat(byOwner.status()).as(byOwner.raw()).isEqualTo(201);
        JsonNode list = api.get("/api/v1/returns", owner2.accessToken()).body();
        assertThat(list.path("items").size()).isEqualTo(2);
        assertThat(list.path("items").get(0).path("costAmount").asString()).isEqualTo("20.00");
    }

    @Test
    void AC_RET_05_ownerCannotReturnAfterTheWindow() {
        var owner = api.registerStore(ApiClient.uniqueLogin("ret05"));
        long rice = product(owner.accessToken(), "Рис", "90.00");
        receive(owner.accessToken(), rice, "5", "60.0000", today().plusDays(365));
        JsonNode sale = sell(owner.accessToken(), rice, "1", "90.00", null, "90.00", "CASH");

        clock.advance(Duration.ofDays(15));
        var session = relogin(owner);
        var response = giveBack(session.accessToken(), sale.path("id").asLong(), itemOf(sale), "1", "SALEABLE");
        assertThat(response.status()).isEqualTo(422);
        assertThat(response.code()).isEqualTo("RETURN_WINDOW_EXPIRED");
        assertThat(response.body().path("params").path("windowDays").asInt()).isEqualTo(14);
        JsonNode returnable = api.get("/api/v1/sales/" + sale.path("id").asLong() + "/returnable",
                session.accessToken()).body();
        assertThat(returnable.path("windowExpired").asBoolean()).isTrue();
    }

    @Test
    void AC_RET_07_expiredBatchForcesDamagedAndTheUserSeesWhy() {
        var owner = api.registerStore(ApiClient.uniqueLogin("ret07"));
        long milk = product(owner.accessToken(), "Молоко", "80.00");
        long batch = receive(owner.accessToken(), milk, "3", "50.0000", today().plusDays(1));
        JsonNode sale = sell(owner.accessToken(), milk, "1", "80.00", null, "80.00", "CARD");

        clock.advance(Duration.ofDays(2));
        var session = relogin(owner);
        JsonNode returnable = api.get("/api/v1/sales/" + sale.path("id").asLong() + "/returnable",
                session.accessToken()).body();
        assertThat(returnable.path("lines").get(0).path("saleableLimit").asString()).isEqualTo("0.000");
        var response = giveBack(session.accessToken(), sale.path("id").asLong(), itemOf(sale), "1", "SALEABLE");
        assertThat(response.status()).as(response.raw()).isEqualTo(201);
        JsonNode line = response.body().path("lines").get(0);
        assertThat(line.path("condition").asString()).isEqualTo("SALEABLE");
        assertThat(line.path("forcedDamaged").asBoolean()).isTrue();
        assertThat(line.path("parts").get(0).path("damaged").asBoolean()).isTrue();
        assertThat(response.body().path("damagedWriteOff").path("id").asLong()).isPositive();
        assertThat(batchQty(batch)).isEqualByComparingTo("2");
    }

    @Test
    void AC_RET_09_sameKeyTwiceCreatesOneReturn() {
        var owner = api.registerStore(ApiClient.uniqueLogin("ret09"));
        String token = owner.accessToken();
        long salt = product(token, "Соль", "25.00");
        receive(token, salt, "10", "10.0000", today().plusDays(300));
        JsonNode sale = sell(token, salt, "2", "25.00", null, "50.00", "CARD");
        Map<String, String> sameKey = key();
        var body = request(sale.path("id").asLong(), itemOf(sale), "1", "SALEABLE");

        var first = api.send("POST", "/api/v1/returns", token, body, sameKey);
        var second = api.send("POST", "/api/v1/returns", token, body, sameKey);
        assertThat(first.status()).isEqualTo(201);
        assertThat(second.status()).isEqualTo(201);
        assertThat(second.header("Idempotent-Replayed")).contains("true");
        assertThat(second.body().path("id").asLong()).isEqualTo(first.body().path("id").asLong());
        assertThat(jdbc.queryForObject("select count(*) from customer_return where sale_id = ?", Long.class,
                sale.path("id").asLong())).isEqualTo(1);
        assertThat(jdbc.queryForObject("select returned_qty from sale_item where sale_id = ?", BigDecimal.class,
                sale.path("id").asLong())).isEqualByComparingTo("1");
        var changed = api.send("POST", "/api/v1/returns", token,
                request(sale.path("id").asLong(), itemOf(sale), "2", "SALEABLE"), sameKey);
        assertThat(changed.code()).isEqualTo("IDEMPOTENCY_CONFLICT");
    }

    @Test
    void parallelReturnsOfOneReceiptNeverExceedSold() throws Exception {
        var owner = api.registerStore(ApiClient.uniqueLogin("ret.par"));
        String token = owner.accessToken();
        long sugar = product(token, "Сахар", "70.00");
        long batch = receive(token, sugar, "10", "45.0000", today().plusDays(200));
        JsonNode sale = sell(token, sugar, "5", "70.00", null, "350.00", "CARD");
        long saleId = sale.path("id").asLong();
        long item = itemOf(sale);

        int threads = 10;
        var executor = Executors.newFixedThreadPool(threads);
        var start = new CountDownLatch(1);
        List<Future<ApiClient.Response>> results = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            Callable<ApiClient.Response> call = () -> {
                start.await();
                return giveBack(token, saleId, item, "1", "SALEABLE");
            };
            results.add(executor.submit(call));
        }
        start.countDown();
        int created = 0;
        int exceeded = 0;
        for (Future<ApiClient.Response> result : results) {
            var response = result.get();
            if (response.status() == 201) {
                created++;
            } else if ("RETURN_QTY_EXCEEDED".equals(response.code())) {
                exceeded++;
            }
        }
        executor.shutdown();
        assertThat(created).isEqualTo(5);
        assertThat(exceeded).isEqualTo(5);
        assertThat(jdbc.queryForObject("select returned_qty from sale_item where id = ?", BigDecimal.class, item))
                .isEqualByComparingTo("5");
        assertThat(jdbc.queryForObject("select sum(refund_amount) from customer_return where sale_id = ?",
                BigDecimal.class, saleId)).isEqualByComparingTo("350.00");
        assertThat(batchQty(batch)).isEqualByComparingTo("10");
        // Номера возвратов без повторов и пропусков
        assertThat(jdbc.queryForList("select number from customer_return where store_id = ? order by number",
                Long.class, owner.storeId())).containsExactly(1L, 2L, 3L, 4L, 5L);
    }
}
