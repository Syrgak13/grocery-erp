package kg.groceryerp.sales;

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
 * Касса (Sprint 5): AC-POS-01, 02, 03, 05, 07, 08; AC-DISC-02, 03, 06, 07; AC-BATCH-03 (FEFO и ручной выбор), AC-BATCH-04;
 * EXPIRED_ONLY (FR-147); NFR-023 (повтор с тем же ключом во время первого запроса); NFR-024 (20 параллельных продаж
 * последней единицы); избранное на кассе (D-046).
 */
class SaleIT extends ApiIntegrationTest {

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

    private static Map<String, Object> line(long productId, String qty, String price) {
        return new HashMap<>(Map.of("productId", productId, "quantity", qty, "clientUnitPrice", price));
    }

    private static Map<String, Object> sale(String total, String payment, List<Map<String, Object>> lines) {
        Map<String, Object> body = new HashMap<>(Map.of("lines", lines, "paymentMethod", payment, "clientTotal", total));
        if (payment.equals("CASH")) {
            body.put("cashReceived", total);
        }
        return body;
    }

    private ApiClient.Response sell(String token, Map<String, Object> body) {
        return api.send("POST", "/api/v1/sales", token, body, key());
    }

    private BigDecimal batchQty(long batchId) {
        return jdbc.queryForObject("select qty_on_hand from batch where id = ?", BigDecimal.class, batchId);
    }

    private long saleMovements(long batchId) {
        return jdbc.queryForObject("select count(*) from stock_movement where batch_id = ? and type = 'SALE'",
                Long.class, batchId);
    }

    // ------------------------------------------------------------------ проведение

    @Test
    void AC_POS_01_threeLinesArePostedWithFefoMovementsAndCostAtAverage() {
        var owner = api.registerStore(ApiClient.uniqueLogin("pos01"));
        String token = owner.accessToken();
        long kefir = product(token, "Кефир", "55.00");
        long bread = product(token, "Хлеб", "30.00");
        long milk = product(token, "Молоко", "70.00");
        long kefirLate = receive(token, kefir, "5", "38.0000", today().plusDays(20));
        long kefirEarly = receive(token, kefir, "2", "40.0000", today().plusDays(3));
        long breadBatch = receive(token, bread, "10", "20.0000", today().plusDays(2));
        long milkBatch = receive(token, milk, "4", "50.0000", today().plusDays(5));

        var response = sell(token, sale("265.00", "CASH",
                List.of(line(kefir, "3", "55.00"), line(bread, "1", "30.00"), line(milk, "1", "70.00"))));
        assertThat(response.status()).as(response.raw()).isEqualTo(201);
        JsonNode body = response.body();
        assertThat(body.path("number").asLong()).isEqualTo(1);
        assertThat(body.path("totalAmount").asString()).isEqualTo("265.00");
        // FEFO: сначала ранняя партия (2 шт), затем поздняя (1 шт)
        JsonNode allocations = body.path("lines").get(0).path("allocations");
        assertThat(allocations.size()).isEqualTo(2);
        assertThat(allocations.get(0).path("batchId").asLong()).isEqualTo(kefirEarly);
        assertThat(allocations.get(0).path("quantity").asString()).isEqualTo("2.000");
        // Себестоимость по средней: (5 × 38 + 2 × 40) / 7 = 38,5714 → 3 × 38,5714 = 115,71
        assertThat(body.path("lines").get(0).path("unitCost").asString()).isEqualTo("38.5714");
        assertThat(body.path("lines").get(0).path("costAmount").asString()).isEqualTo("115.71");
        assertThat(batchQty(kefirEarly)).isEqualByComparingTo("0");
        assertThat(batchQty(kefirLate)).isEqualByComparingTo("4");
        assertThat(batchQty(breadBatch)).isEqualByComparingTo("9");
        assertThat(batchQty(milkBatch)).isEqualByComparingTo("3");
        assertThat(saleMovements(kefirEarly) + saleMovements(kefirLate) + saleMovements(breadBatch)
                + saleMovements(milkBatch)).isEqualTo(4);
        assertThat(jdbc.queryForObject("select count(*) from audit_log where event_type = 'SALE_POSTED' and entity_id = ?",
                Long.class, body.path("id").asLong())).isEqualTo(1);
    }

    @Test
    void AC_POS_02_shortageChangesNoBatchOfTheReceipt() {
        var owner = api.registerStore(ApiClient.uniqueLogin("pos02"));
        String token = owner.accessToken();
        long water = product(token, "Вода", "40.00");
        long juice = product(token, "Сок", "90.00");
        long waterBatch = receive(token, water, "5", "20.0000", today().plusDays(30));
        long juiceBatch = receive(token, juice, "2", "60.0000", today().plusDays(30));

        var response = sell(token, sale("310.00", "CARD", List.of(line(water, "1", "40.00"), line(juice, "3", "90.00"))));
        assertThat(response.status()).as(response.raw()).isEqualTo(409);
        assertThat(response.code()).isEqualTo("STOCK_INSUFFICIENT");
        assertThat(response.body().path("params").path("available").asString()).isEqualTo("2.000");
        assertThat(batchQty(waterBatch)).isEqualByComparingTo("5");
        assertThat(batchQty(juiceBatch)).isEqualByComparingTo("2");
        assertThat(jdbc.queryForObject("select count(*) from sale where store_id = ?", Long.class, owner.storeId()))
                .isZero();
    }

    @Test
    void AC_POS_03_sameKeyReplaysOnceAndDifferentBodyConflicts() {
        var owner = api.registerStore(ApiClient.uniqueLogin("pos03"));
        String token = owner.accessToken();
        long water = product(token, "Вода", "40.00");
        long batch = receive(token, water, "5", "20.0000", today().plusDays(30));
        var headers = key();

        var first = api.send("POST", "/api/v1/sales", token, sale("80.00", "CARD", List.of(line(water, "2", "40.00"))),
                headers);
        var second = api.send("POST", "/api/v1/sales", token, sale("80.00", "CARD", List.of(line(water, "2", "40.00"))),
                headers);
        assertThat(first.status()).as(first.raw()).isEqualTo(201);
        assertThat(second.status()).isEqualTo(201);
        assertThat(second.header("Idempotent-Replayed")).contains("true");
        assertThat(second.body().path("number").asLong()).isEqualTo(first.body().path("number").asLong());
        assertThat(batchQty(batch)).isEqualByComparingTo("3");

        var conflict = api.send("POST", "/api/v1/sales", token,
                sale("40.00", "CARD", List.of(line(water, "1", "40.00"))), headers);
        assertThat(conflict.status()).isEqualTo(409);
        assertThat(conflict.code()).isEqualTo("IDEMPOTENCY_CONFLICT");
        assertThat(batchQty(batch)).isEqualByComparingTo("3");
    }

    @Test
    void NFR_023_parallelRequestsWithOneKeyCreateOneSale() throws Exception {
        var owner = api.registerStore(ApiClient.uniqueLogin("pos03p"));
        String token = owner.accessToken();
        long water = product(token, "Вода", "40.00");
        long batch = receive(token, water, "10", "20.0000", today().plusDays(30));
        var headers = key();
        var body = sale("40.00", "CARD", List.of(line(water, "1", "40.00")));

        List<ApiClient.Response> responses = runTogether(5,
                () -> new ApiClient(port).send("POST", "/api/v1/sales", token, body, headers));
        for (var response : responses) {
            assertThat(response.status() == 201 || "REQUEST_IN_PROGRESS".equals(response.code()))
                    .as(response.status() + " " + response.raw()).isTrue();
        }
        assertThat(jdbc.queryForObject("select count(*) from sale where store_id = ?", Long.class, owner.storeId()))
                .isEqualTo(1);
        assertThat(batchQty(batch)).isEqualByComparingTo("9");
    }

    @Test
    void NFR_024_twentyParallelSalesOfTheLastUnitExactlyOneSucceeds() throws Exception {
        var owner = api.registerStore(ApiClient.uniqueLogin("pos24"));
        String token = owner.accessToken();
        long water = product(token, "Вода", "40.00");
        long batch = receive(token, water, "1", "20.0000", today().plusDays(30));

        List<ApiClient.Response> responses = runTogether(20,
                () -> new ApiClient(port).send("POST", "/api/v1/sales", token,
                        sale("40.00", "CARD", List.of(line(water, "1", "40.00"))), key()));
        long ok = responses.stream().filter(r -> r.status() == 201).count();
        assertThat(ok).as(responses.stream().map(r -> r.status() + " " + r.code()).toList().toString()).isEqualTo(1);
        assertThat(responses.stream().filter(r -> r.status() != 201))
                .allSatisfy(r -> assertThat(r.code()).isIn("STOCK_INSUFFICIENT", "CONCURRENCY_RETRY"));
        assertThat(batchQty(batch)).isEqualByComparingTo("0");
        assertThat(saleMovements(batch)).isEqualTo(1);
    }

    @Test
    void AC_POS_05_cashChangeAndInsufficientCash() {
        var owner = api.registerStore(ApiClient.uniqueLogin("pos05"));
        String token = owner.accessToken();
        long rice = product(token, "Рис", "735.50");
        receive(token, rice, "3", "500.0000", today().plusDays(90));
        var body = sale("735.50", "CASH", List.of(line(rice, "1", "735.50")));

        body.put("cashReceived", "700.00");
        var short1 = sell(token, body);
        assertThat(short1.status()).isEqualTo(422);
        assertThat(short1.code()).isEqualTo("CASH_INSUFFICIENT");

        body.put("cashReceived", "1000.00");
        var ok = sell(token, body);
        assertThat(ok.status()).as(ok.raw()).isEqualTo(201);
        assertThat(ok.body().path("changeAmount").asString()).isEqualTo("264.50");
    }

    @Test
    void AC_POS_07_priceChangedIsRejectedWithCurrentPrices() {
        var owner = api.registerStore(ApiClient.uniqueLogin("pos07"));
        String token = owner.accessToken();
        long water = product(token, "Вода", "45.00");
        long batch = receive(token, water, "5", "20.0000", today().plusDays(30));

        var response = sell(token, sale("40.00", "CARD", List.of(line(water, "1", "40.00"))));
        assertThat(response.status()).as(response.raw()).isEqualTo(409);
        assertThat(response.code()).isEqualTo("PRICE_CHANGED");
        assertThat(response.raw()).contains("45.00");
        assertThat(batchQty(batch)).isEqualByComparingTo("5");
    }

    @Test
    void AC_POS_08_staffSeesOnlyOwnSalesOfToday() {
        var owner = api.registerStore(ApiClient.uniqueLogin("pos08"));
        String token = owner.accessToken();
        var staff = api.createActiveStaff(owner, ApiClient.uniqueLogin("pos08.staff"));
        long water = product(token, "Вода", "40.00");
        receive(token, water, "10", "20.0000", today().plusDays(30));
        var ownerSale = sell(token, sale("40.00", "CARD", List.of(line(water, "1", "40.00"))));
        var staffSale = sell(staff.accessToken(), sale("80.00", "CARD", List.of(line(water, "2", "40.00"))));
        assertThat(staffSale.status()).as(staffSale.raw()).isEqualTo(201);
        // STAFF не получает себестоимость (CLAUDE.md, правило 7)
        assertThat(staffSale.body().has("costAmount")).isFalse();
        assertThat(staffSale.body().path("lines").get(0).has("unitCost")).isFalse();

        JsonNode list = api.get("/api/v1/sales", staff.accessToken()).body();
        assertThat(list.path("items").size()).isEqualTo(1);
        assertThat(list.path("items").get(0).path("id").asLong()).isEqualTo(staffSale.body().path("id").asLong());
        assertThat(list.path("items").get(0).has("grossProfit")).isFalse();
        var foreign = api.get("/api/v1/sales/" + ownerSale.body().path("id").asLong(), staff.accessToken());
        assertThat(foreign.status()).isEqualTo(404);
        assertThat(api.get("/api/v1/sales", token).body().path("items").size()).isEqualTo(2);
        JsonNode summary = api.get("/api/v1/sales/my-summary", staff.accessToken()).body();
        assertThat(summary.path("count").asLong()).isEqualTo(1);
        assertThat(summary.path("totalAmount").asString()).isEqualTo("80.00");

        clock.advance(Duration.ofDays(1));
        staff = api.loginOk(staff.me().path("login").asString(), ApiClient.STRONG_PASSWORD);
        token = api.loginOk(owner.me().path("login").asString(), ApiClient.STRONG_PASSWORD).accessToken();
        assertThat(api.get("/api/v1/sales", staff.accessToken()).body().path("items").size()).isZero();
        assertThat(api.get("/api/v1/sales/" + staffSale.body().path("id").asLong(), staff.accessToken()).status())
                .isEqualTo(404);
        assertThat(api.get("/api/v1/sales/" + staffSale.body().path("id").asLong(), token).status()).isEqualTo(200);
    }

    // ------------------------------------------------------------------ скидки

    @Test
    void AC_DISC_02_03_staffLimitIsCheckedOnTheServer() {
        var owner = api.registerStore(ApiClient.uniqueLogin("disc02"));
        String token = owner.accessToken();
        var staff = api.createActiveStaff(owner, ApiClient.uniqueLogin("disc02.staff"));
        long water = product(token, "Вода", "100.00");
        long batch = receive(token, water, "10", "20.0000", today().plusDays(30));

        Map<String, Object> fifteen = line(water, "1", "100.00");
        fifteen.put("discount", Map.of("type", "PERCENT", "value", "15"));
        var byStaff = sell(staff.accessToken(), sale("85.00", "CARD", List.of(fifteen)));
        assertThat(byStaff.status()).isEqualTo(422);
        assertThat(byStaff.code()).isEqualTo("DISCOUNT_LIMIT_EXCEEDED");

        Map<String, Object> half = new HashMap<>(Map.of("lines", List.of(line(water, "1", "100.00")),
                "receiptDiscountPct", "50", "paymentMethod", "CARD", "clientTotal", "50.00"));
        var bypass = sell(staff.accessToken(), half);
        assertThat(bypass.status()).isEqualTo(422);
        assertThat(bypass.code()).isEqualTo("DISCOUNT_LIMIT_EXCEEDED");
        assertThat(batchQty(batch)).isEqualByComparingTo("10");

        var byOwner = sell(token, sale("85.00", "CARD", List.of(fifteen)));
        assertThat(byOwner.status()).as(byOwner.raw()).isEqualTo(201);
        assertThat(byOwner.body().path("discountAmount").asString()).isEqualTo("15.00");
        assertThat(jdbc.queryForObject("select discount_applied_by from sale_item where sale_id = ?", Long.class,
                byOwner.body().path("id").asLong())).isEqualTo(owner.userId());
    }

    @Test
    void AC_DISC_07_belowCostWarningOnlyForOwner() {
        var owner = api.registerStore(ApiClient.uniqueLogin("disc07"));
        String token = owner.accessToken();
        var staff = api.createActiveStaff(owner, ApiClient.uniqueLogin("disc07.staff"));
        long cheese = product(token, "Сыр", "50.00");
        receive(token, cheese, "10", "45.0000", today().plusDays(30));
        Map<String, Object> discounted = line(cheese, "1", "50.00");
        discounted.put("discount", Map.of("type", "AMOUNT", "value", "10"));

        JsonNode forOwner = api.post("/api/v1/sales/quote", token, Map.of("lines", List.of(discounted))).body();
        assertThat(forOwner.path("totalAmount").asString()).isEqualTo("40.00");
        assertThat(forOwner.path("warnings").toString()).contains("BELOW_COST");
        Map<String, Object> staffLine = line(cheese, "1", "50.00");
        staffLine.put("discount", Map.of("type", "AMOUNT", "value", "5"));
        var forStaff = api.post("/api/v1/sales/quote", staff.accessToken(), Map.of("lines", List.of(staffLine)));
        assertThat(forStaff.status()).as(forStaff.raw()).isEqualTo(200);
        assertThat(forStaff.body().path("totalAmount").asString()).isEqualTo("45.00");
        assertThat(forStaff.raw()).doesNotContain("BELOW_COST").doesNotContain("unitCost");

        var posted = sell(token, sale("40.00", "CARD", List.of(discounted)));
        assertThat(posted.status()).as(posted.raw()).isEqualTo(201);
        assertThat(posted.body().path("lines").get(0).path("belowCost").asBoolean()).isTrue();
    }

    // ------------------------------------------------------------------ партии

    @Test
    void AC_BATCH_04_AC_DISC_06_markdownIsSoldAtTheLowerPrice() {
        var owner = api.registerStore(ApiClient.uniqueLogin("mark04"));
        String token = owner.accessToken();
        var staff = api.createActiveStaff(owner, ApiClient.uniqueLogin("mark04.staff"));
        long yogurt = product(token, "Йогурт", "50.00");
        long early = receive(token, yogurt, "2", "20.0000", today().plusDays(2));
        receive(token, yogurt, "5", "20.0000", today().plusDays(20));

        var notLower = api.put("/api/v1/batches/" + early + "/markdown", token, Map.of("price", "50.00"));
        assertThat(notLower.status()).isEqualTo(422);
        assertThat(notLower.code()).isEqualTo("MARKDOWN_NOT_LOWER");
        assertThat(api.put("/api/v1/batches/" + early + "/markdown", staff.accessToken(), Map.of("price", "30.00"))
                .status()).isEqualTo(403);
        var set = api.put("/api/v1/batches/" + early + "/markdown", token, Map.of("price", "30.00"));
        assertThat(set.status()).as(set.raw()).isEqualTo(200);
        assertThat(set.body().path("markdownPrice").asString()).isEqualTo("30.00");

        // 2 шт из уценённой по 30,00 + 1 шт по 50,00 = 110,00
        var response = sell(staff.accessToken(), sale("110.00", "CARD", List.of(line(yogurt, "3", "50.00"))));
        assertThat(response.status()).as(response.raw()).isEqualTo(201);
        JsonNode line = response.body().path("lines").get(0);
        assertThat(line.path("totalAmount").asString()).isEqualTo("110.00");
        assertThat(line.path("markdownAmount").asString()).isEqualTo("40.00");
        assertThat(line.path("allocations").get(0).path("unitPrice").asString()).isEqualTo("30.00");
        assertThat(jdbc.queryForObject("select count(*) from audit_log where event_type = 'BATCH_MARKDOWN_SET' "
                + "and entity_id = ?", Long.class, early)).isEqualTo(1);
    }

    @Test
    void AC_BATCH_03_blockedBatchIsSkippedByFefoAndRejectedManually() {
        var owner = api.registerStore(ApiClient.uniqueLogin("blk03"));
        String token = owner.accessToken();
        long milk = product(token, "Молоко", "70.00");
        long early = receive(token, milk, "3", "50.0000", today().plusDays(2));
        long late = receive(token, milk, "3", "50.0000", today().plusDays(10));
        assertThat(api.post("/api/v1/batches/" + early + "/block", token, Map.of("reason", "Вздутые пакеты")).status())
                .isEqualTo(200);

        Map<String, Object> manual = line(milk, "1", "70.00");
        manual.put("manualBatchId", early);
        var rejected = sell(token, sale("70.00", "CARD", List.of(manual)));
        assertThat(rejected.status()).isEqualTo(422);
        assertThat(rejected.code()).isEqualTo("BATCH_BLOCKED");

        var ok = sell(token, sale("70.00", "CARD", List.of(line(milk, "1", "70.00"))));
        assertThat(ok.status()).as(ok.raw()).isEqualTo(201);
        assertThat(batchQty(early)).isEqualByComparingTo("3");
        assertThat(batchQty(late)).isEqualByComparingTo("2");
    }

    @Test
    void BR_033_manualBatchIsTakenFirstAndRestGoesByFefo() {
        var owner = api.registerStore(ApiClient.uniqueLogin("man33"));
        String token = owner.accessToken();
        long milk = product(token, "Молоко", "70.00");
        long early = receive(token, milk, "3", "50.0000", today().plusDays(2));
        long late = receive(token, milk, "1", "50.0000", today().plusDays(10));

        Map<String, Object> manual = line(milk, "2", "70.00");
        manual.put("manualBatchId", late);
        var ok = sell(token, sale("140.00", "CARD", List.of(manual)));
        assertThat(ok.status()).as(ok.raw()).isEqualTo(201);
        JsonNode allocations = ok.body().path("lines").get(0).path("allocations");
        assertThat(allocations.get(0).path("batchId").asLong()).isEqualTo(late);
        assertThat(allocations.get(0).path("manual").asBoolean()).isTrue();
        assertThat(allocations.get(1).path("batchId").asLong()).isEqualTo(early);
        assertThat(batchQty(late)).isEqualByComparingTo("0");
        assertThat(batchQty(early)).isEqualByComparingTo("2");
    }

    @Test
    void FR_147_onlyExpiredStockGivesExpiredOnly() {
        var owner = api.registerStore(ApiClient.uniqueLogin("exp147"));
        String token = owner.accessToken();
        long cream = product(token, "Сметана", "60.00");
        long batch = receive(token, cream, "4", "40.0000", today().plusDays(1));
        clock.advance(Duration.ofDays(3));
        token = api.loginOk(owner.me().path("login").asString(), ApiClient.STRONG_PASSWORD).accessToken();

        var quote = api.post("/api/v1/sales/quote", token, Map.of("lines", List.of(line(cream, "1", "60.00"))));
        assertThat(quote.code()).isEqualTo("EXPIRED_ONLY");
        var response = sell(token, sale("60.00", "CARD", List.of(line(cream, "1", "60.00"))));
        assertThat(response.status()).isEqualTo(409);
        assertThat(response.code()).isEqualTo("EXPIRED_ONLY");
        assertThat(response.body().path("params").path("productName").asString()).isEqualTo("Сметана");
        assertThat(batchQty(batch)).isEqualByComparingTo("4");
    }

    @Test
    void FR_145_quoteWarnsWhenBatchExpiresTomorrow() {
        var owner = api.registerStore(ApiClient.uniqueLogin("q145"));
        String token = owner.accessToken();
        long cream = product(token, "Сметана", "60.00");
        receive(token, cream, "4", "40.0000", today().plusDays(1));

        var quote = api.post("/api/v1/sales/quote", token, Map.of("lines", List.of(line(cream, "2", "60.00"))));
        assertThat(quote.status()).as(quote.raw()).isEqualTo(200);
        assertThat(quote.body().path("totalAmount").asString()).isEqualTo("120.00");
        assertThat(quote.body().path("warnings").toString()).contains("EXPIRES_SOON");
    }

    // ------------------------------------------------------------------ избранное

    @Test
    void D_046_favoritesAreOrderedAndLimitedTo24() {
        var owner = api.registerStore(ApiClient.uniqueLogin("fav46"));
        String token = owner.accessToken();
        var staff = api.createActiveStaff(owner, ApiClient.uniqueLogin("fav46.staff"));
        List<Long> ids = new ArrayList<>();
        for (int i = 1; i <= 25; i++) {
            ids.add(product(token, "Товар " + i, "10.00"));
        }
        for (int i = 0; i < 24; i++) {
            var response = api.put("/api/v1/products/" + ids.get(i) + "/favorite", token,
                    Map.of("favorite", true, "sortOrder", 24 - i));
            assertThat(response.status()).as(response.raw()).isEqualTo(200);
        }
        var over = api.put("/api/v1/products/" + ids.get(24) + "/favorite", token, Map.of("favorite", true));
        assertThat(over.status()).isEqualTo(422);
        assertThat(over.code()).isEqualTo("FAVORITES_LIMIT");
        assertThat(api.put("/api/v1/products/" + ids.get(24) + "/favorite", staff.accessToken(),
                Map.of("favorite", true)).status()).isEqualTo(403);

        JsonNode favorites = api.get("/api/v1/products/favorites", staff.accessToken()).body();
        assertThat(favorites.size()).isEqualTo(24);
        assertThat(favorites.get(0).path("id").asLong()).isEqualTo(ids.get(23));
        assertThat(favorites.get(0).path("posSortOrder").asInt()).isEqualTo(1);

        assertThat(api.put("/api/v1/products/" + ids.get(0) + "/favorite", token, Map.of("favorite", false)).status())
                .isEqualTo(200);
        assertThat(api.put("/api/v1/products/" + ids.get(24) + "/favorite", token, Map.of("favorite", true)).status())
                .isEqualTo(200);
    }

    private static List<ApiClient.Response> runTogether(int threads, Callable<ApiClient.Response> call) throws Exception {
        var executor = Executors.newFixedThreadPool(threads);
        var start = new CountDownLatch(1);
        try {
            List<Future<ApiClient.Response>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(executor.submit(() -> {
                    start.await();
                    return call.call();
                }));
            }
            start.countDown();
            List<ApiClient.Response> responses = new ArrayList<>();
            for (var future : futures) {
                responses.add(future.get());
            }
            return responses;
        } finally {
            executor.shutdownNow();
        }
    }
}
