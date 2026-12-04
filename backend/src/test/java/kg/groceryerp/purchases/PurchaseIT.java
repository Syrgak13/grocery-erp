package kg.groceryerp.purchases;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import kg.groceryerp.support.ApiClient;
import kg.groceryerp.support.ApiIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/**
 * Приёмка, партии и движения: AC-PUR-01, 03–07, 10, 11; AC-BATCH-01, 02, 06, 07; AC-INV-01 (приёмки и отмены),
 * 02, 03, 07; AC-CAT-05, AC-CAT-07; NFR-023 (идемпотентность).
 */
class PurchaseIT extends ApiIntegrationTest {

    @Autowired
    JdbcTemplate jdbc;

    private LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), ZoneId.of("Asia/Bishkek"));
    }

    private long product(String token, String name, boolean trackExpiry, Object... extra) {
        Map<String, Object> body = new HashMap<>(Map.of("name", name, "unit", "PCS", "retailPrice", "80.00",
                "trackExpiry", trackExpiry));
        for (int i = 0; i < extra.length; i += 2) {
            body.put((String) extra[i], extra[i + 1]);
        }
        var response = api.post("/api/v1/products", token, body);
        assertThat(response.status()).as(response.raw()).isEqualTo(201);
        return response.body().path("id").asLong();
    }

    private static Map<String, Object> line(long productId, String qty, String cost, LocalDate expiry) {
        Map<String, Object> line = new HashMap<>(Map.of("productId", productId, "quantity", qty, "unitCost", cost));
        if (expiry != null) {
            line.put("expiryDate", expiry.toString());
        }
        return line;
    }

    private long draft(String token, List<Map<String, Object>> lines) {
        var response = api.post("/api/v1/purchases", token, Map.of("lines", lines));
        assertThat(response.status()).as(response.raw()).isEqualTo(201);
        return response.body().path("id").asLong();
    }

    private ApiClient.Response post(String token, long id, Map<String, Object> flags, String key) {
        return api.send("POST", "/api/v1/purchases/" + id + "/post", token, flags, Map.of("Idempotency-Key", key));
    }

    private JsonNode postOk(String token, long id) {
        var response = post(token, id, Map.of(), UUID.randomUUID().toString());
        assertThat(response.status()).as(response.raw()).isEqualTo(200);
        return response.body();
    }

    private JsonNode receive(String token, List<Map<String, Object>> lines) {
        return postOk(token, draft(token, lines));
    }

    private ApiClient.Response cancel(String token, long id) {
        return api.send("POST", "/api/v1/purchases/" + id + "/cancel", token, null,
                Map.of("Idempotency-Key", UUID.randomUUID().toString()));
    }

    private JsonNode card(String token, long productId) {
        return api.get("/api/v1/products/" + productId, token).body();
    }

    @Test
    void AC_PUR_01_twoLinesOfOneProductGiveTwoBatchesAndTwoMovements() {
        var owner = api.registerStore(ApiClient.uniqueLogin("pur01"));
        long milk = product(owner.accessToken(), "Молоко", true);
        JsonNode posted = receive(owner.accessToken(), List.of(
                line(milk, "10", "50.00", today().plusDays(5)),
                line(milk, "30", "60.00", today().plusDays(9))));

        assertThat(posted.path("status").asString()).isEqualTo("POSTED");
        assertThat(posted.path("number").asLong()).isEqualTo(1);
        assertThat(posted.path("totalAmount").asString()).isEqualTo("2300.00");
        JsonNode batches = api.get("/api/v1/products/" + milk + "/batches", owner.accessToken()).body();
        assertThat(batches).hasSize(2);
        // AC-BATCH-01: ACTIVE, остаток = принятому, номера уникальны
        assertThat(batches.get(0).path("status").asString()).isEqualTo("ACTIVE");
        assertThat(batches.get(0).path("qtyOnHand").asString()).isEqualTo("10.000");
        assertThat(batches.get(1).path("qtyOnHand").asString()).isEqualTo("30.000");
        assertThat(batches.get(0).path("number").asLong()).isNotEqualTo(batches.get(1).path("number").asLong());
        assertThat(posted.path("lines").get(0).path("batchNumber").asLong()).isEqualTo(batches.get(0).path("number").asLong());

        JsonNode movements = api.get("/api/v1/movements?productId=" + milk, owner.accessToken()).body().path("items");
        assertThat(movements).hasSize(2);
        assertThat(movements.findValuesAsString("type")).containsOnly("RECEIPT");

        // AC-PUR-02 через API: (10 × 50 + 30 × 60) / 40 = 57,5000; наценка (80 − 57,5) / 57,5 = 39,13 %
        JsonNode card = card(owner.accessToken(), milk);
        assertThat(card.path("qtyOnHand").asString()).isEqualTo("40.000");
        assertThat(card.path("available").asString()).isEqualTo("40.000");
        assertThat(card.path("avgCost").asString()).isEqualTo("57.5000");
        assertThat(card.path("lastPurchasePrice").asString()).isEqualTo("60.0000");
        assertThat(card.path("markupPct").asString()).isEqualTo("39.13");
    }

    @Test
    void AC_PUR_03_expiryRulesOnPosting() {
        var owner = api.registerStore(ApiClient.uniqueLogin("pur03"));
        long kefir = product(owner.accessToken(), "Кефир", true);
        // Правило срока проверяется уже при сохранении черновика
        var missing = api.post("/api/v1/purchases", owner.accessToken(), Map.of("lines", List.of(line(kefir, "5", "40", null))));
        assertThat(missing.status()).isEqualTo(400);
        assertThat(missing.code()).isEqualTo("EXPIRY_REQUIRED");
        assertThat(missing.body().path("errors").get(0).path("field").asString()).isEqualTo("lines[0].expiryDate");

        var expired = postDraft(owner.accessToken(), List.of(line(kefir, "5", "40", today().minusDays(1))));
        assertThat(expired.status()).isEqualTo(422);
        assertThat(expired.code()).isEqualTo("EXPIRED_ON_RECEIPT");
        // Ничего не изменилось
        assertThat(card(owner.accessToken(), kefir).path("qtyOnHand").asString()).isEqualTo("0.000");
    }

    private ApiClient.Response postDraft(String token, List<Map<String, Object>> lines) {
        return post(token, draft(token, lines), Map.of(), UUID.randomUUID().toString());
    }

    @Test
    void AC_PUR_04_suspiciousExpiryNeedsConfirmation() {
        var owner = api.registerStore(ApiClient.uniqueLogin("pur04"));
        long yogurt = product(owner.accessToken(), "Йогурт", true, "shelfLifeDays", 10);
        long id = draft(owner.accessToken(), List.of(line(yogurt, "6", "35", today().plusDays(30))));

        var warned = post(owner.accessToken(), id, Map.of(), UUID.randomUUID().toString());
        assertThat(warned.status()).isEqualTo(422);
        assertThat(warned.code()).isEqualTo("CONFIRMATION_REQUIRED");
        JsonNode warning = warned.body().path("params").path("warnings").get(0);
        assertThat(warning.path("code").asString()).isEqualTo("EXPIRY_SUSPICIOUS");
        // Номер строки — индекс, как в полях ошибок lines[0]
        assertThat(warning.path("line").asInt()).isEqualTo(0);

        var confirmed = post(owner.accessToken(), id, Map.of("confirmSuspiciousExpiry", true), UUID.randomUUID().toString());
        assertThat(confirmed.status()).as(confirmed.raw()).isEqualTo(200);
        assertThat(confirmed.body().path("status").asString()).isEqualTo("POSTED");
    }

    @Test
    void AC_PUR_11_zeroCostNeedsConfirmationAndEntersAverageAsZero() {
        var owner = api.registerStore(ApiClient.uniqueLogin("pur11"));
        long water = product(owner.accessToken(), "Вода", false);
        receive(owner.accessToken(), List.of(line(water, "20", "30", null)));
        long bonus = draft(owner.accessToken(), List.of(line(water, "4", "0", null)));
        var warned = post(owner.accessToken(), bonus, Map.of(), UUID.randomUUID().toString());
        assertThat(warned.code()).isEqualTo("CONFIRMATION_REQUIRED");
        assertThat(warned.body().path("params").path("warnings").get(0).path("code").asString()).isEqualTo("ZERO_COST");

        assertThat(post(owner.accessToken(), bonus, Map.of("confirmZeroCost", true), UUID.randomUUID().toString()).status())
                .isEqualTo(200);
        assertThat(card(owner.accessToken(), water).path("avgCost").asString()).isEqualTo("25.0000");
    }

    @Test
    void AC_PUR_05_postedDocumentCannotBeChangedOrDeleted() {
        var owner = api.registerStore(ApiClient.uniqueLogin("pur05"));
        long water = product(owner.accessToken(), "Вода", false);
        JsonNode posted = receive(owner.accessToken(), List.of(line(water, "3", "20", null)));
        String path = "/api/v1/purchases/" + posted.path("id").asLong();

        var changed = api.put(path, owner.accessToken(), Map.of("lines", List.of(line(water, "4", "20", null)),
                "version", posted.path("version").asLong()));
        assertThat(changed.status()).isEqualTo(409);
        assertThat(changed.code()).isEqualTo("DOCUMENT_NOT_DRAFT");
        var deleted = api.send("DELETE", path, owner.accessToken(), null, Map.of());
        assertThat(deleted.status()).isEqualTo(409);
        assertThat(deleted.code()).isEqualTo("DOCUMENT_NOT_DRAFT");
        // Черновик удалить можно
        long draftId = draft(owner.accessToken(), List.of());
        assertThat(api.send("DELETE", "/api/v1/purchases/" + draftId, owner.accessToken(), null, Map.of()).status())
                .isEqualTo(204);
    }

    @Test
    void AC_PUR_06_cancelReversesUntouchedBatchesAndRefusesConsumed() {
        var owner = api.registerStore(ApiClient.uniqueLogin("pur06"));
        long water = product(owner.accessToken(), "Вода", false);
        receive(owner.accessToken(), List.of(line(water, "10", "50", null)));
        JsonNode second = receive(owner.accessToken(), List.of(line(water, "10", "70", null)));
        assertThat(card(owner.accessToken(), water).path("avgCost").asString()).isEqualTo("60.0000");

        var cancelled = cancel(owner.accessToken(), second.path("id").asLong());
        assertThat(cancelled.status()).as(cancelled.raw()).isEqualTo(200);
        assertThat(cancelled.body().path("status").asString()).isEqualTo("CANCELLED");
        JsonNode card = card(owner.accessToken(), water);
        assertThat(card.path("qtyOnHand").asString()).isEqualTo("10.000");
        // D-018: отмена по текущей средней, средняя не меняется
        assertThat(card.path("avgCost").asString()).isEqualTo("60.0000");
        JsonNode reversal = api.get("/api/v1/movements?productId=" + water, owner.accessToken()).body().path("items").get(0);
        assertThat(reversal.path("type").asString()).isEqualTo("RECEIPT_REVERSAL");
        assertThat(reversal.path("qtyDelta").asString()).isEqualTo("-10.000");
        assertThat(reversal.path("costAmount").asString()).isEqualTo("-600.00");
        assertThat(jdbc.queryForObject("select count(*) from audit_log where event_type = 'DOCUMENT_CANCELLED' and entity_id = ?",
                Long.class, second.path("id").asLong())).isEqualTo(1);
        // Повторная отмена — документ уже не проведён
        assertThat(cancel(owner.accessToken(), second.path("id").asLong()).code()).isEqualTo("DOCUMENT_NOT_POSTED");

        // Партия, из которой ушла хотя бы 0,001 (имитация расхода до спринта продаж) → BATCH_ALREADY_USED
        JsonNode third = receive(owner.accessToken(), List.of(line(water, "5", "50", null)));
        jdbc.update("update batch set qty_on_hand = qty_on_hand - 1 where id = ?",
                third.path("lines").get(0).path("batchId").asLong());
        var refused = cancel(owner.accessToken(), third.path("id").asLong());
        assertThat(refused.status()).isEqualTo(409);
        assertThat(refused.code()).isEqualTo("BATCH_ALREADY_USED");
    }

    @Test
    void AC_PUR_07_samePostKeyGivesOneDocumentAndSameAnswer() {
        var owner = api.registerStore(ApiClient.uniqueLogin("pur07"));
        long water = product(owner.accessToken(), "Вода", false);
        long id = draft(owner.accessToken(), List.of(line(water, "12", "25", null)));
        String key = UUID.randomUUID().toString();

        var first = post(owner.accessToken(), id, Map.of(), key);
        var second = post(owner.accessToken(), id, Map.of(), key);
        assertThat(first.status()).isEqualTo(200);
        assertThat(second.status()).isEqualTo(200);
        assertThat(second.header("Idempotent-Replayed")).contains("true");
        assertThat(first.header("Idempotent-Replayed")).isEmpty();
        assertThat(second.body()).isEqualTo(first.body());
        assertThat(card(owner.accessToken(), water).path("qtyOnHand").asString()).isEqualTo("12.000");
        assertThat(jdbc.queryForObject("select count(*) from stock_movement where product_id = ?", Long.class, water))
                .isEqualTo(1);

        // Тот же ключ с другим запросом → конфликт; без ключа → 400
        assertThat(post(owner.accessToken(), id, Map.of("confirmZeroCost", true), key).code())
                .isEqualTo("IDEMPOTENCY_CONFLICT");
        var noKey = api.post("/api/v1/purchases/" + id + "/post", owner.accessToken(), Map.of());
        assertThat(noKey.status()).isEqualTo(400);
        assertThat(noKey.code()).isEqualTo("IDEMPOTENCY_KEY_REQUIRED");
    }

    @Test
    void concurrentPostsWithDifferentKeysPostOnce() throws Exception {
        var owner = api.registerStore(ApiClient.uniqueLogin("purcc"));
        long water = product(owner.accessToken(), "Вода", false);
        long id = draft(owner.accessToken(), List.of(line(water, "7", "25", null)));
        List<Callable<ApiClient.Response>> tasks = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            tasks.add(() -> post(owner.accessToken(), id, Map.of(), UUID.randomUUID().toString()));
        }
        List<Integer> statuses = new ArrayList<>();
        try (var pool = Executors.newFixedThreadPool(4)) {
            for (var future : pool.invokeAll(tasks)) {
                var response = future.get();
                statuses.add(response.status());
                if (response.status() != 200) {
                    assertThat(response.code()).isIn("DOCUMENT_NOT_DRAFT", "CONCURRENCY_RETRY");
                }
            }
        }
        assertThat(statuses).filteredOn(s -> s == 200).hasSize(1);
        assertThat(card(owner.accessToken(), water).path("qtyOnHand").asString()).isEqualTo("7.000");
    }

    @Test
    void AC_PUR_10_staffWithPermissionSeesOnlyOwnDocuments() {
        var owner = api.registerStore(ApiClient.uniqueLogin("pur10"));
        var staff = api.createActiveStaff(owner, ApiClient.uniqueLogin("pur10.staff"));
        assertThat(api.put("/api/v1/users/" + staff.userId() + "/permissions", owner.accessToken(),
                Map.of("permissions", List.of("purchase.receive"))).status()).isEqualTo(200);
        String staffToken = api.loginOk(staff.me().path("login").asString(), ApiClient.STRONG_PASSWORD).accessToken();
        long water = product(owner.accessToken(), "Вода", false);

        long ownersDoc = draft(owner.accessToken(), List.of(line(water, "1", "20", null)));
        long staffDoc = draft(staffToken, List.of(line(water, "2", "20", null)));
        JsonNode own = postOk(staffToken, staffDoc);
        assertThat(own.path("lines").get(0).path("unitCost").asString()).isEqualTo("20.0000");

        assertThat(api.get("/api/v1/purchases/" + ownersDoc, staffToken).status()).isEqualTo(404);
        var listed = api.get("/api/v1/purchases", staffToken);
        JsonNode list = listed.body();
        assertThat(list.path("totalItems").asLong()).as(listed.raw()).isEqualTo(1);
        assertThat(list.path("items").get(0).path("id").asLong()).isEqualTo(staffDoc);
        assertThat(api.get("/api/v1/purchases", owner.accessToken()).body().path("totalItems").asLong()).isEqualTo(2);
        // Отмена — только OWNER
        assertThat(cancel(staffToken, staffDoc).status()).isEqualTo(403);
    }

    @Test
    void AC_BATCH_02_depletedBatchIsHiddenWithoutAllFilter() {
        var owner = api.registerStore(ApiClient.uniqueLogin("bat02"));
        long water = product(owner.accessToken(), "Вода", false);
        JsonNode posted = receive(owner.accessToken(), List.of(line(water, "4", "20", null)));
        cancel(owner.accessToken(), posted.path("id").asLong());

        assertThat(api.get("/api/v1/products/" + water + "/batches", owner.accessToken()).body()).isEmpty();
        JsonNode all = api.get("/api/v1/products/" + water + "/batches?all=true", owner.accessToken()).body();
        assertThat(all).hasSize(1);
        assertThat(all.get(0).path("status").asString()).isEqualTo("DEPLETED");
        assertThat(all.get(0).path("qtyOnHand").asString()).isEqualTo("0.000");
    }

    @Test
    void AC_BATCH_06_AC_INV_03_staffGetsNoCostFields() {
        var owner = api.registerStore(ApiClient.uniqueLogin("bat06"));
        var staff = api.createActiveStaff(owner, ApiClient.uniqueLogin("bat06.staff"));
        long water = product(owner.accessToken(), "Вода", false);
        JsonNode posted = receive(owner.accessToken(), List.of(line(water, "4", "20", null)));
        long batchId = posted.path("lines").get(0).path("batchId").asLong();
        Set<String> costFields = Set.of("unitCost", "costAmount", "avgCostAfter", "avgCost", "lastPurchasePrice");

        JsonNode staffBatch = api.get("/api/v1/products/" + water + "/batches", staff.accessToken()).body().get(0);
        JsonNode staffMovement = api.get("/api/v1/movements?batchId=" + batchId, staff.accessToken()).body()
                .path("items").get(0);
        assertThat(staffBatch.propertyNames()).doesNotContainAnyElementsOf(costFields).contains("qtyOnHand");
        assertThat(api.get("/api/v1/batches/" + batchId, staff.accessToken()).body().propertyNames())
                .doesNotContainAnyElementsOf(costFields);
        assertThat(staffMovement.propertyNames()).doesNotContainAnyElementsOf(costFields).contains("qtyDelta");
        assertThat(api.get("/api/v1/movements?batchId=" + batchId, owner.accessToken()).body().path("items").get(0)
                .path("avgCostAfter").asString()).isEqualTo("20.0000");
        assertThat(api.get("/api/v1/batches/" + batchId, owner.accessToken()).body().path("unitCost").asString())
                .isEqualTo("20.0000");
    }

    @Test
    void AC_BATCH_07_productWithoutExpiryGetsBatchWithEmptyExpiry() {
        var owner = api.registerStore(ApiClient.uniqueLogin("bat07"));
        long soap = product(owner.accessToken(), "Мыло", false);
        JsonNode posted = receive(owner.accessToken(), List.of(line(soap, "10", "35", null)));
        JsonNode batch = api.get("/api/v1/batches/" + posted.path("lines").get(0).path("batchId").asLong(),
                owner.accessToken()).body();
        assertThat(batch.path("expiryDate").isNull()).isTrue();
        assertThat(batch.path("expired").asBoolean()).isFalse();
        // Срок у такого товара запрещён
        var withExpiry = api.post("/api/v1/purchases", owner.accessToken(),
                Map.of("lines", List.of(line(soap, "1", "35", today().plusDays(10)))));
        assertThat(withExpiry.code()).isEqualTo("EXPIRY_NOT_ALLOWED");
    }

    @Test
    void AC_INV_02_expiredBatchCountsInStockButNotAvailable() {
        var owner = api.registerStore(ApiClient.uniqueLogin("inv02"));
        long milk = product(owner.accessToken(), "Молоко", true);
        receive(owner.accessToken(), List.of(
                line(milk, "5", "50", today().plusDays(30)),
                line(milk, "3", "50", today().plusDays(1))));
        clock.advance(Duration.ofDays(2));
        // Токен доступа за двое суток истёк — новый вход
        String token = api.loginOk(owner.me().path("login").asString(), ApiClient.STRONG_PASSWORD).accessToken();

        JsonNode card = card(token, milk);
        assertThat(card.path("qtyOnHand").asString()).isEqualTo("8.000");
        assertThat(card.path("available").asString()).isEqualTo("5.000");
        JsonNode batches = api.get("/api/v1/products/" + milk + "/batches", token).body();
        assertThat(batches.findValues("expired")).extracting(JsonNode::asBoolean).containsExactlyInAnyOrder(true, false);
    }

    @Test
    void AC_INV_07_lowStockFilterShowsProductsWithNothingAvailable() {
        var owner = api.registerStore(ApiClient.uniqueLogin("inv07"));
        long stocked = product(owner.accessToken(), "Есть", false);
        long empty = product(owner.accessToken(), "Нет", false);
        receive(owner.accessToken(), List.of(line(stocked, "2", "10", null)));

        JsonNode items = api.get("/api/v1/products?lowStock=true", owner.accessToken()).body().path("items");
        assertThat(items.findValues("id")).extracting(JsonNode::asLong).containsExactly(empty);
    }

    @Test
    void AC_CAT_05_AC_CAT_07_stockBlocksArchiveAndLocksUnit() {
        var owner = api.registerStore(ApiClient.uniqueLogin("cat05s"));
        long sugar = product(owner.accessToken(), "Сахар", false);
        receive(owner.accessToken(), List.of(line(sugar, "3", "70", null)));

        var archive = api.post("/api/v1/products/" + sugar + "/archive", owner.accessToken(), null);
        assertThat(archive.status()).isEqualTo(409);
        assertThat(archive.code()).isEqualTo("PRODUCT_HAS_STOCK");
        assertThat(archive.body().path("params").path("qty").asString()).isEqualTo("3.000");

        JsonNode card = card(owner.accessToken(), sugar);
        assertThat(card.path("unitLocked").asBoolean()).isTrue();
        var unit = api.put("/api/v1/products/" + sugar, owner.accessToken(), Map.of("name", "Сахар", "unit", "KG",
                "retailPrice", "80.00", "trackExpiry", false, "version", card.path("version").asLong()));
        assertThat(unit.code()).isEqualTo("UNIT_LOCKED");
    }

    @Test
    void archivedProductCannotBeReceived() {
        var owner = api.registerStore(ApiClient.uniqueLogin("purarc"));
        long old = product(owner.accessToken(), "Старый", false);
        long id = draft(owner.accessToken(), List.of(line(old, "1", "10", null)));
        api.post("/api/v1/products/" + old + "/archive", owner.accessToken(), null);
        var response = post(owner.accessToken(), id, Map.of(), UUID.randomUUID().toString());
        assertThat(response.status()).isEqualTo(422);
        assertThat(response.code()).isEqualTo("PRODUCT_ARCHIVED");
    }

    @Test
    void piecesMustBeWhole() {
        var owner = api.registerStore(ApiClient.uniqueLogin("purpcs"));
        long water = product(owner.accessToken(), "Вода", false);
        var response = api.post("/api/v1/purchases", owner.accessToken(),
                Map.of("lines", List.of(line(water, "1.5", "10", null))));
        assertThat(response.status()).isEqualTo(400);
        assertThat(response.code()).isEqualTo("VALIDATION_QUANTITY_SCALE");
    }

    /** AC-INV-01 (часть спринта 3): случайные приёмки и отмены не дают расхождений партий и движений. */
    @Test
    void AC_INV_01_randomReceiptsAndCancelsKeepBatchesEqualToMovements() {
        var owner = api.registerStore(ApiClient.uniqueLogin("inv01"));
        String token = owner.accessToken();
        long[] products = {product(token, "А", false), product(token, "Б", false), product(token, "В", true)};
        Random random = new Random(20261204);
        List<Long> posted = new ArrayList<>();
        for (int step = 0; step < 40; step++) {
            if (!posted.isEmpty() && random.nextInt(4) == 0) {
                long id = posted.remove(random.nextInt(posted.size()));
                assertThat(cancel(token, id).status()).isEqualTo(200);
                continue;
            }
            List<Map<String, Object>> lines = new ArrayList<>();
            for (int i = 0, n = 1 + random.nextInt(3); i < n; i++) {
                int p = random.nextInt(products.length);
                lines.add(line(products[p], Integer.toString(1 + random.nextInt(20)),
                        (1 + random.nextInt(9000)) / 100 + "." + random.nextInt(10),
                        p == 2 ? today().plusDays(5 + random.nextInt(60)) : null));
            }
            posted.add(receive(token, lines).path("id").asLong());
        }

        assertThat(jdbc.queryForObject("""
                select count(*) from batch b where b.store_id = ? and b.qty_on_hand <>
                  (select coalesce(sum(m.qty_delta), 0) from stock_movement m where m.batch_id = b.id)""",
                Long.class, owner.storeId())).isZero();
        assertThat(jdbc.queryForObject("""
                select count(*) from product_stock s where s.store_id = ? and s.qty_on_hand <>
                  (select coalesce(sum(b.qty_on_hand), 0) from batch b where b.product_id = s.product_id)""",
                Long.class, owner.storeId())).isZero();
        assertThat(jdbc.queryForObject("select count(*) from batch where store_id = ? and qty_on_hand < 0",
                Long.class, owner.storeId())).isZero();
        BigDecimal received = jdbc.queryForObject(
                "select sum(quantity) from purchase_item i join purchase p on p.id = i.purchase_id where p.store_id = ? and p.status = 'POSTED'",
                BigDecimal.class, owner.storeId());
        BigDecimal onHand = jdbc.queryForObject("select sum(qty_on_hand) from product_stock where store_id = ?",
                BigDecimal.class, owner.storeId());
        assertThat(onHand).isEqualByComparingTo(received);
    }
}
