package kg.groceryerp.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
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
 * Списания, инвентаризация, блокировка, сверка, стоимость склада и импорт: AC-WO-01, 03, 07, 08; AC-ADJ-01, 03–05, 07;
 * AC-BATCH-03 («доступно»); AC-INV-01, 04, 05; AC-CAT-08; NFR-023 и параллельные документы одного товара.
 */
class StockDocumentsIT extends ApiIntegrationTest {

    @Autowired
    JdbcTemplate jdbc;

    private LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), ZoneId.of("Asia/Bishkek"));
    }

    private static Map<String, String> key() {
        return Map.of("Idempotency-Key", UUID.randomUUID().toString());
    }

    private long product(String token, String name, boolean trackExpiry) {
        var response = api.post("/api/v1/products", token, Map.of("name", name, "unit", "PCS", "retailPrice", "80.00",
                "trackExpiry", trackExpiry));
        assertThat(response.status()).as(response.raw()).isEqualTo(201);
        return response.body().path("id").asLong();
    }

    /** Приёмка одной строки; возвращает id партии. */
    private long receive(String token, long productId, String qty, String cost, LocalDate expiry) {
        Map<String, Object> line = new HashMap<>(Map.of("productId", productId, "quantity", qty, "unitCost", cost));
        if (expiry != null) {
            line.put("expiryDate", expiry.toString());
        }
        long id = api.post("/api/v1/purchases", token, Map.of("lines", List.of(line))).body().path("id").asLong();
        var posted = api.send("POST", "/api/v1/purchases/" + id + "/post", token, Map.of("confirmSuspiciousExpiry", true),
                key());
        assertThat(posted.status()).as(posted.raw()).isEqualTo(200);
        return posted.body().path("lines").get(0).path("batchId").asLong();
    }

    private ApiClient.Response writeOff(String token, long batchId, String qty, String reason, String comment) {
        Map<String, Object> line = new HashMap<>(Map.of("batchId", batchId, "quantity", qty, "reason", reason));
        if (comment != null) {
            line.put("comment", comment);
        }
        return api.send("POST", "/api/v1/write-offs", token, Map.of("lines", List.of(line)), key());
    }

    private JsonNode card(String token, long productId) {
        return api.get("/api/v1/products/" + productId, token).body();
    }

    private JsonNode batch(String token, long batchId) {
        return api.get("/api/v1/batches/" + batchId, token).body();
    }

    private ApiClient.Session staffWith(ApiClient.Session owner, String prefix, String... permissions) {
        var staff = api.createActiveStaff(owner, ApiClient.uniqueLogin(prefix));
        assertThat(api.put("/api/v1/users/" + staff.userId() + "/permissions", owner.accessToken(),
                Map.of("permissions", List.of(permissions))).status()).isEqualTo(200);
        return api.loginOk(staff.me().path("login").asString(), ApiClient.STRONG_PASSWORD);
    }

    private ApiClient.Response adjust(String token, long productId, String counted, String reason, Map<String, Object> extra) {
        Map<String, Object> body = new HashMap<>(Map.of("productId", productId, "countedQty", counted));
        if (reason != null) {
            body.put("reason", reason);
        }
        body.putAll(extra);
        return api.send("POST", "/api/v1/stock-adjustments", token, body, key());
    }

    // ------------------------------------------------------------------ списания

    @Test
    void AC_WO_01_02_writeOffChecksBatchStockAndFixesCostAtAverage() {
        var owner = api.registerStore(ApiClient.uniqueLogin("wo01"));
        String token = owner.accessToken();
        long water = product(token, "Вода", false);
        long batchId = receive(token, water, "3", "123.4567", null);

        var tooMuch = writeOff(token, batchId, "4", "DAMAGED", null);
        assertThat(tooMuch.status()).isEqualTo(409);
        assertThat(tooMuch.code()).isEqualTo("STOCK_INSUFFICIENT");
        assertThat(tooMuch.body().path("params").path("available").asString()).isEqualTo("3.000");

        var ok = writeOff(token, batchId, "3", "DAMAGED", null);
        assertThat(ok.status()).as(ok.raw()).isEqualTo(201);
        assertThat(ok.body().path("totalCost").asString()).isEqualTo("370.37");
        assertThat(ok.body().path("number").asLong()).isEqualTo(1);
        assertThat(ok.body().path("lines").get(0).path("unitCost").asString()).isEqualTo("123.4567");
        assertThat(batch(token, batchId).path("status").asString()).isEqualTo("DEPLETED");
        assertThat(card(token, water).path("qtyOnHand").asString()).isEqualTo("0.000");
        JsonNode movement = api.get("/api/v1/movements?batchId=" + batchId, token).body().path("items").get(0);
        assertThat(movement.path("type").asString()).isEqualTo("WRITE_OFF");
        assertThat(movement.path("qtyDelta").asString()).isEqualTo("-3.000");
        assertThat(movement.path("docType").asString()).isEqualTo("WRITE_OFF");
    }

    @Test
    void writeOffValidationAndExpiredReason() {
        var owner = api.registerStore(ApiClient.uniqueLogin("wo05"));
        String token = owner.accessToken();
        long kefir = product(token, "Кефир", true);
        long batchId = receive(token, kefir, "5", "40", today().plusDays(3));

        var notExpired = writeOff(token, batchId, "1", "EXPIRED", null);
        assertThat(notExpired.code()).isEqualTo("REASON_EXPIRED_NOT_EXPIRED");
        assertThat(notExpired.body().path("errors").get(0).path("field").asString()).isEqualTo("lines[0].reason");
        assertThat(writeOff(token, batchId, "1", "OTHER", "  ").code()).isEqualTo("COMMENT_REQUIRED");
        assertThat(writeOff(token, batchId, "1.5", "DAMAGED", null).code()).isEqualTo("VALIDATION_QUANTITY_SCALE");
        var noKey = api.post("/api/v1/write-offs", token, Map.of("lines", List.of(Map.of("batchId", batchId,
                "quantity", "1", "reason", "DAMAGED"))));
        assertThat(noKey.code()).isEqualTo("IDEMPOTENCY_KEY_REQUIRED");
        assertThat(card(token, kefir).path("qtyOnHand").asString()).isEqualTo("5.000");
    }

    @Test
    void NFR_023_sameWriteOffKeyGivesOneDocument() {
        var owner = api.registerStore(ApiClient.uniqueLogin("wo.idem"));
        String token = owner.accessToken();
        long water = product(token, "Вода", false);
        long batchId = receive(token, water, "10", "20", null);
        Map<String, Object> body = Map.of("lines", List.of(Map.of("batchId", batchId, "quantity", "2", "reason", "DAMAGED")));
        Map<String, String> sameKey = key();
        var first = api.send("POST", "/api/v1/write-offs", token, body, sameKey);
        var second = api.send("POST", "/api/v1/write-offs", token, body, sameKey);
        assertThat(first.status()).isEqualTo(201);
        assertThat(second.status()).isEqualTo(201);
        assertThat(second.header("Idempotent-Replayed")).contains("true");
        assertThat(second.body().path("id").asLong()).isEqualTo(first.body().path("id").asLong());
        assertThat(card(token, water).path("qtyOnHand").asString()).isEqualTo("8.000");
        var other = api.send("POST", "/api/v1/write-offs", token,
                Map.of("lines", List.of(Map.of("batchId", batchId, "quantity", "3", "reason", "DAMAGED"))), sameKey);
        assertThat(other.code()).isEqualTo("IDEMPOTENCY_CONFLICT");
    }

    @Test
    void AC_WO_03_bulkExpiredWriteOffMakesOneDocumentAndChecksBatchCount() {
        var owner = api.registerStore(ApiClient.uniqueLogin("wo03"));
        String login = owner.me().path("login").asString();
        String token = owner.accessToken();
        long milk = product(token, "Молоко", true);
        long cheese = product(token, "Сыр", true);
        long b1 = receive(token, milk, "4", "50", today().plusDays(1));
        long b2 = receive(token, milk, "6", "60", today().plusDays(2));
        long b3 = receive(token, cheese, "2", "300", today().plusDays(2));
        receive(token, cheese, "1", "300", today().plusDays(30));
        clock.advance(Duration.ofDays(3));
        token = api.loginOk(login, ApiClient.STRONG_PASSWORD).accessToken();

        JsonNode preview = api.post("/api/v1/write-offs/bulk-expired/preview", token, null).body();
        assertThat(preview.path("batchCount").asInt()).isEqualTo(3);
        // milk avg (4×50 + 6×60)/10 = 56; 10 × 56 = 560; cheese 2 × 300 = 600
        assertThat(preview.path("totalCost").asString()).isEqualTo("1160.00");

        var stale = api.send("POST", "/api/v1/write-offs/bulk-expired", token, Map.of("expectedBatchCount", 2), key());
        assertThat(stale.status()).isEqualTo(409);
        assertThat(stale.code()).isEqualTo("BATCH_SET_CHANGED");
        assertThat(stale.body().path("params").path("actual").asInt()).isEqualTo(3);

        var posted = api.send("POST", "/api/v1/write-offs/bulk-expired", token, Map.of("expectedBatchCount", 3), key());
        assertThat(posted.status()).as(posted.raw()).isEqualTo(201);
        assertThat(posted.body().path("kind").asString()).isEqualTo("BULK_EXPIRED");
        assertThat(posted.body().path("lines")).hasSize(3);
        assertThat(posted.body().path("lines").findValuesAsString("reason")).containsOnly("EXPIRED");
        for (long b : List.of(b1, b2, b3)) {
            assertThat(batch(token, b).path("qtyOnHand").asString()).isEqualTo("0.000");
        }
        assertThat(card(token, cheese).path("qtyOnHand").asString()).isEqualTo("1.000");
        assertThat(api.post("/api/v1/write-offs/bulk-expired/preview", token, null).body().path("batchCount").asInt()).isZero();
    }

    @Test
    void AC_WO_07_reversalRestoresBatchAndAverage() {
        var owner = api.registerStore(ApiClient.uniqueLogin("wo07"));
        String token = owner.accessToken();
        long water = product(token, "Вода", false);
        long first = receive(token, water, "10", "40", null);
        var doc = writeOff(token, first, "4", "DAMAGED", null).body();
        receive(token, water, "6", "50", null);
        assertThat(card(token, water).path("avgCost").asString()).isEqualTo("45.0000");

        var reversal = api.send("POST", "/api/v1/write-offs/" + doc.path("id").asLong() + "/reverse", token, null, key());
        assertThat(reversal.status()).as(reversal.raw()).isEqualTo(201);
        assertThat(reversal.body().path("kind").asString()).isEqualTo("REVERSAL");
        assertThat(reversal.body().path("reversedWriteOffId").asLong()).isEqualTo(doc.path("id").asLong());
        assertThat(batch(token, first).path("qtyOnHand").asString()).isEqualTo("10.000");
        // (12 × 45 + 4 × 40) / 16 = 43,75
        assertThat(card(token, water).path("avgCost").asString()).isEqualTo("43.7500");
        assertThat(card(token, water).path("qtyOnHand").asString()).isEqualTo("16.000");
        assertThat(api.get("/api/v1/write-offs/" + doc.path("id").asLong(), token).body().path("status").asString())
                .isEqualTo("REVERSED");
        var again = api.send("POST", "/api/v1/write-offs/" + doc.path("id").asLong() + "/reverse", token, null, key());
        assertThat(again.code()).isEqualTo("DOCUMENT_NOT_POSTED");
        var ofReversal = api.send("POST", "/api/v1/write-offs/" + reversal.body().path("id").asLong() + "/reverse", token,
                null, key());
        assertThat(ofReversal.code()).isEqualTo("DOCUMENT_NOT_POSTED");
    }

    @Test
    void AC_WO_08_staffWithWriteOffRightGetsNoCosts() {
        var owner = api.registerStore(ApiClient.uniqueLogin("wo08"));
        long water = product(owner.accessToken(), "Вода", false);
        long batchId = receive(owner.accessToken(), water, "5", "20", null);
        var staff = staffWith(owner, "wo08.staff", "stock.writeoff");

        var posted = writeOff(staff.accessToken(), batchId, "1", "SPOILED", null);
        assertThat(posted.status()).as(posted.raw()).isEqualTo(201);
        List<String> costFields = List.of("totalCost", "unitCost", "costAmount");
        assertThat(posted.body().propertyNames()).doesNotContainAnyElementsOf(costFields);
        assertThat(posted.body().path("lines").get(0).propertyNames()).doesNotContainAnyElementsOf(costFields);
        JsonNode listed = api.get("/api/v1/write-offs", staff.accessToken()).body().path("items").get(0);
        assertThat(listed.path("totalCost").isNull()).isTrue();
        assertThat(api.get("/api/v1/write-offs", owner.accessToken()).body().path("items").get(0).path("totalCost")
                .asString()).isEqualTo("20.00");
        // Отмена и массовое списание — только OWNER
        assertThat(api.send("POST", "/api/v1/write-offs/" + posted.body().path("id").asLong() + "/reverse",
                staff.accessToken(), null, key()).status()).isEqualTo(403);
    }

    // ------------------------------------------------------------------ инвентаризация

    @Test
    void AC_ADJ_01_05_shortageByFefoWithoutSumsForStaff() {
        var owner = api.registerStore(ApiClient.uniqueLogin("adj01"));
        String token = owner.accessToken();
        long milk = product(token, "Молоко", true);
        long near = receive(token, milk, "4", "40", today().plusDays(2));
        long far = receive(token, milk, "6", "40", today().plusDays(9));
        var staff = staffWith(owner, "adj01.staff", "stock.count");

        var created = api.post("/api/v1/stock-counts", staff.accessToken(), Map.of("scopeType", "LIST",
                "productIds", List.of(milk)));
        assertThat(created.status()).as(created.raw()).isEqualTo(201);
        long id = created.body().path("id").asLong();
        assertThat(created.body().path("lines").get(0).path("bookQty").asString()).isEqualTo("10.000");
        var entered = api.put("/api/v1/stock-counts/" + id + "/lines", staff.accessToken(), Map.of("lines",
                List.of(Map.of("productId", milk, "countedQty", "5", "reason", "SHORTAGE"))));
        assertThat(entered.status()).as(entered.raw()).isEqualTo(200);
        assertThat(entered.body().path("lines").get(0).path("expectedQtyAtEntry").asString()).isEqualTo("10.000");

        var posted = api.send("POST", "/api/v1/stock-counts/" + id + "/post", staff.accessToken(), Map.of(), key());
        assertThat(posted.status()).as(posted.raw()).isEqualTo(200);
        assertThat(posted.body().path("status").asString()).isEqualTo("POSTED");
        // AC-ADJ-05: у STAFF нет сумм
        assertThat(posted.body().propertyNames()).doesNotContain("shortageCost", "surplusCost");
        assertThat(posted.body().path("lines").get(0).propertyNames()).doesNotContain("unitCost", "costAmount");
        assertThat(posted.body().path("lines").get(0).path("diffQty").asString()).isEqualTo("-5.000");
        // FEFO: 4 из ближайшей, 1 из следующей
        assertThat(batch(token, near).path("qtyOnHand").asString()).isEqualTo("0.000");
        assertThat(batch(token, far).path("qtyOnHand").asString()).isEqualTo("5.000");
        JsonNode ownerView = api.get("/api/v1/stock-counts/" + id, token).body();
        assertThat(ownerView.path("shortageCost").asString()).isEqualTo("200.00");
        assertThat(ownerView.path("surplusCost").asString()).isEqualTo("0.00");
        var movements = api.get("/api/v1/movements?productId=" + milk, token).body().path("items");
        assertThat(movements.findValuesAsString("type")).contains("ADJUSTMENT_MINUS");
        // Проведённую нельзя изменить
        assertThat(api.put("/api/v1/stock-counts/" + id + "/lines", token, Map.of("lines",
                List.of(Map.of("productId", milk, "countedQty", "1")))).code()).isEqualTo("DOCUMENT_NOT_DRAFT");
    }

    @Test
    void AC_ADJ_02_differenceWithoutReasonIsRejected() {
        var owner = api.registerStore(ApiClient.uniqueLogin("adj02"));
        String token = owner.accessToken();
        long water = product(token, "Вода", false);
        receive(token, water, "10", "40", null);
        var noReason = adjust(token, water, "8", null, Map.of());
        assertThat(noReason.code()).isEqualTo("REASON_REQUIRED");
        assertThat(adjust(token, water, "8", "OTHER", Map.of()).code()).isEqualTo("COMMENT_REQUIRED");
        assertThat(card(token, water).path("qtyOnHand").asString()).isEqualTo("10.000");
    }

    @Test
    void AC_ADJ_03_surplusCreatesBatchWithExpiryAndCost() {
        var owner = api.registerStore(ApiClient.uniqueLogin("adj03"));
        String token = owner.accessToken();
        long yogurt = product(token, "Йогурт", true);
        // Нет средней: цену вводит OWNER
        assertThat(adjust(token, yogurt, "3", "SURPLUS", Map.of("expiryDate", today().plusDays(5).toString())).code())
                .isEqualTo("COST_REQUIRED");
        assertThat(adjust(token, yogurt, "3", "SURPLUS", Map.of("unitCost", "30")).code()).isEqualTo("EXPIRY_REQUIRED");
        var withCost = adjust(token, yogurt, "3", "SURPLUS", Map.of("unitCost", "30",
                "expiryDate", today().plusDays(5).toString()));
        assertThat(withCost.status()).as(withCost.raw()).isEqualTo(201);
        assertThat(card(token, yogurt).path("avgCost").asString()).isEqualTo("30.0000");

        // Есть средняя: излишек по средней, цена OWNER игнорируется
        receive(token, yogurt, "3", "50", today().plusDays(10));
        assertThat(card(token, yogurt).path("avgCost").asString()).isEqualTo("40.0000");
        var surplus = adjust(token, yogurt, "9", "SURPLUS", Map.of("unitCost", "99",
                "expiryDate", today().plusDays(4).toString()));
        assertThat(surplus.status()).as(surplus.raw()).isEqualTo(201);
        JsonNode line = surplus.body().path("lines").get(0);
        assertThat(line.path("diffQty").asString()).isEqualTo("3.000");
        assertThat(line.path("unitCost").asString()).isEqualTo("40.0000");
        assertThat(surplus.body().path("surplusCost").asString()).isEqualTo("120.00");
        JsonNode batches = api.get("/api/v1/products/" + yogurt + "/batches", token).body();
        assertThat(batches).hasSize(3);
        assertThat(batches.get(0).path("sourceType").asString()).isEqualTo("STOCK_COUNT");
        assertThat(batches.get(0).path("unitCost").asString()).isEqualTo("40.0000");
        assertThat(card(token, yogurt).path("avgCost").asString()).isEqualTo("40.0000");

        // STAFF не вводит цену
        var staff = staffWith(owner, "adj03.staff", "stock.count");
        assertThat(adjust(staff.accessToken(), yogurt, "10", "SURPLUS", Map.of("unitCost", "1",
                "expiryDate", today().plusDays(4).toString())).code()).isEqualTo("FIELD_NOT_EDITABLE");
    }

    @Test
    void AC_ADJ_04_stockChangedDuringCountNeedsConfirmationAndIsMarked() {
        var owner = api.registerStore(ApiClient.uniqueLogin("adj04"));
        String token = owner.accessToken();
        long water = product(token, "Вода", false);
        long batchId = receive(token, water, "10", "40", null);
        long id = api.post("/api/v1/stock-counts", token, Map.of("scopeType", "ALL")).body().path("id").asLong();
        api.put("/api/v1/stock-counts/" + id + "/lines", token, Map.of("lines",
                List.of(Map.of("productId", water, "countedQty", "8", "reason", "SHORTAGE"))));
        // Во время пересчёта ушла 1 шт (продажи появятся в Sprint 5 — здесь списание)
        assertThat(writeOff(token, batchId, "1", "DAMAGED", null).status()).isEqualTo(201);

        var stale = api.send("POST", "/api/v1/stock-counts/" + id + "/post", token, Map.of(), key());
        assertThat(stale.status()).isEqualTo(409);
        assertThat(stale.code()).isEqualTo("COUNT_STALE");
        JsonNode changed = stale.body().path("params").path("lines").get(0);
        assertThat(changed.path("expectedAtEntry").asString()).isEqualTo("10.000");
        assertThat(changed.path("current").asString()).isEqualTo("9.000");

        var posted = api.send("POST", "/api/v1/stock-counts/" + id + "/post", token, Map.of("confirmChanged", true), key());
        assertThat(posted.status()).as(posted.raw()).isEqualTo(200);
        JsonNode line = posted.body().path("lines").get(0);
        assertThat(line.path("qtyAtPosting").asString()).isEqualTo("9.000");
        assertThat(line.path("diffQty").asString()).isEqualTo("-1.000");
        assertThat(line.path("changedDuringCount").asBoolean()).isTrue();
        assertThat(card(token, water).path("qtyOnHand").asString()).isEqualTo("8.000");
    }

    @Test
    void AC_ADJ_07_quickAdjustmentIsOneLineDocumentWithAudit() {
        var owner = api.registerStore(ApiClient.uniqueLogin("adj07"));
        String token = owner.accessToken();
        long water = product(token, "Вода", false);
        receive(token, water, "10", "40", null);
        var adjusted = adjust(token, water, "12", "RECOUNT", Map.of());
        assertThat(adjusted.status()).as(adjusted.raw()).isEqualTo(201);
        assertThat(adjusted.body().path("scopeType").asString()).isEqualTo("QUICK");
        assertThat(adjusted.body().path("lines")).hasSize(1);
        assertThat(adjusted.body().path("lines").get(0).path("reason").asString()).isEqualTo("RECOUNT");
        assertThat(card(token, water).path("qtyOnHand").asString()).isEqualTo("12.000");
        assertThat(jdbc.queryForObject("select count(*) from audit_log where store_id = ? and event_type = 'STOCK_ADJUSTED'",
                Long.class, owner.storeId())).isEqualTo(1);
        // Быстрые корректировки не видны в списке инвентаризаций без quick=true
        assertThat(api.get("/api/v1/stock-counts", token).body().path("items")).isEmpty();
        assertThat(api.get("/api/v1/stock-counts?quick=true", token).body().path("items")).hasSize(1);
    }

    @Test
    void countDraftCanBeDeletedAndUncountedLinesAreSkipped() {
        var owner = api.registerStore(ApiClient.uniqueLogin("cnt.del"));
        String token = owner.accessToken();
        long a = product(token, "А", false);
        long b = product(token, "Б", false);
        receive(token, a, "5", "10", null);
        receive(token, b, "5", "10", null);
        long draft = api.post("/api/v1/stock-counts", token, Map.of("scopeType", "ALL")).body().path("id").asLong();
        assertThat(api.send("DELETE", "/api/v1/stock-counts/" + draft, token, null, Map.of()).status()).isEqualTo(204);
        assertThat(api.get("/api/v1/stock-counts/" + draft, token).status()).isEqualTo(404);

        long id = api.post("/api/v1/stock-counts", token, Map.of("scopeType", "ALL")).body().path("id").asLong();
        assertThat(api.send("POST", "/api/v1/stock-counts/" + id + "/post", token, Map.of(), key()).code())
                .isEqualTo("VALIDATION_REQUIRED");
        api.put("/api/v1/stock-counts/" + id + "/lines", token, Map.of("lines",
                List.of(Map.of("productId", a, "countedQty", "5"))));
        var posted = api.send("POST", "/api/v1/stock-counts/" + id + "/post", token, Map.of(), key());
        assertThat(posted.status()).as(posted.raw()).isEqualTo(200);
        assertThat(posted.body().path("countedCount").asInt()).isEqualTo(1);
        assertThat(card(token, b).path("qtyOnHand").asString()).isEqualTo("5.000");
    }

    // ------------------------------------------------------------------ блокировка, сверка, стоимость

    @Test
    void AC_BATCH_03_blockedBatchIsNotAvailableButCanBeWrittenOff() {
        var owner = api.registerStore(ApiClient.uniqueLogin("bat03"));
        String token = owner.accessToken();
        long milk = product(token, "Молоко", true);
        long first = receive(token, milk, "4", "40", today().plusDays(2));
        receive(token, milk, "6", "40", today().plusDays(9));
        var blocked = api.post("/api/v1/batches/" + first + "/block", token, Map.of("reason", "Вздутые пакеты"));
        assertThat(blocked.status()).as(blocked.raw()).isEqualTo(200);
        assertThat(blocked.body().path("status").asString()).isEqualTo("BLOCKED");
        assertThat(card(token, milk).path("qtyOnHand").asString()).isEqualTo("10.000");
        assertThat(card(token, milk).path("available").asString()).isEqualTo("6.000");
        assertThat(writeOff(token, first, "4", "DAMAGED", null).status()).isEqualTo(201);
        assertThat(api.post("/api/v1/batches/" + first + "/unblock", token, null).body().path("status").asString())
                .isEqualTo("DEPLETED");
        assertThat(api.post("/api/v1/batches/" + first + "/block", token, null).code()).isEqualTo("BATCH_DEPLETED");
    }

    @Test
    void AC_INV_04_reconciliationReportsDistortedBatchAndFixesNothing() {
        var owner = api.registerStore(ApiClient.uniqueLogin("inv04"));
        String token = owner.accessToken();
        long water = product(token, "Вода", false);
        long batchId = receive(token, water, "10", "40", null);
        assertThat(api.get("/api/v1/stock/reconciliation/latest", token).status()).isEqualTo(204);
        var clean = api.post("/api/v1/stock/reconciliation", token, null);
        assertThat(clean.status()).as(clean.raw()).isEqualTo(200);
        assertThat(clean.body().path("issueCount").asInt()).isZero();

        jdbc.update("update batch set qty_on_hand = 9 where id = ?", batchId);
        var run = api.post("/api/v1/stock/reconciliation", token, null).body();
        assertThat(run.path("issueCount").asInt()).isEqualTo(2);
        JsonNode latest = api.get("/api/v1/stock/reconciliation/latest", token).body();
        assertThat(latest.path("id").asLong()).isEqualTo(run.path("id").asLong());
        JsonNode batchIssue = null;
        for (JsonNode issue : latest.path("issues")) {
            if (issue.path("kind").asString().equals("BATCH_VS_MOVEMENTS")) {
                batchIssue = issue;
            }
        }
        assertThat(batchIssue).isNotNull();
        assertThat(batchIssue.path("batchNumber").asLong()).isEqualTo(batch(token, batchId).path("number").asLong());
        assertThat(batchIssue.path("difference").asString()).isEqualTo("-1.000");
        assertThat(batchIssue.path("productName").asString()).isEqualTo("Вода");
        // Сверка только сообщает
        assertThat(jdbc.queryForObject("select qty_on_hand from batch where id = ?", BigDecimal.class, batchId))
                .isEqualByComparingTo("9");
        jdbc.update("update batch set qty_on_hand = 10 where id = ?", batchId);
    }

    @Test
    void AC_INV_05_stockValueIsSumOfRoundedProductValues() {
        var owner = api.registerStore(ApiClient.uniqueLogin("inv05"));
        String token = owner.accessToken();
        long a = product(token, "А", false);
        long b = product(token, "Б", false);
        receive(token, a, "3", "10.3333", null);
        receive(token, b, "7", "1.1111", null);
        JsonNode value = api.get("/api/v1/stock/value", token).body();
        // 3 × 10,3333 = 31,00; 7 × 1,1111 = 7,78
        assertThat(value.path("totalValue").asString()).isEqualTo("38.78");
        assertThat(value.path("productCount").asInt()).isEqualTo(2);
    }

    // ------------------------------------------------------------------ импорт

    @Test
    void AC_CAT_08_importIsAllOrNothingAndFastForThousandRows() {
        var owner = api.registerStore(ApiClient.uniqueLogin("cat08"));
        String token = owner.accessToken();
        String header = "Название;Категория;Единица;Цена продажи;Учёт сроков;Срок годности, дней;Штрихкод;"
                + "Начальный остаток;Себестоимость единицы;Годен до\n";
        String expiry = today().plusDays(20).format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy"));
        StringBuilder bad = new StringBuilder(header)
                .append("Хлеб;Выпечка;шт;30,00;нет;;;10;18;\n")
                .append("Кефир;Молочные/Кефир;шт;;да;7;;5;40;").append(expiry).append('\n')
                .append("Сыр;Молочные/Сыры/Твёрдые;кг;800;да;;;1,5;500;\n");
        // Файл больше 2 МБ — 400 с ошибкой поля file, а не 500
        var tooLarge = api.upload("/api/v1/products/import", token, "big.csv", new byte[2 * 1024 * 1024 + 1]);
        assertThat(tooLarge.status()).as(tooLarge.raw()).isEqualTo(400);
        assertThat(tooLarge.raw()).contains("\"field\":\"file\"");
        var invalid = api.upload("/api/v1/products/import", token, "bad.csv", bad.toString().getBytes(StandardCharsets.UTF_8));
        assertThat(invalid.status()).as(invalid.raw()).isEqualTo(422);
        assertThat(invalid.code()).isEqualTo("IMPORT_INVALID");
        List<String> reported = new ArrayList<>();
        invalid.body().path("params").path("errors").forEach(e ->
                reported.add(e.path("row").asInt() + ":" + e.path("field").asString() + ":" + e.path("code").asString()));
        assertThat(reported).contains("3:retailPrice:VALIDATION_REQUIRED", "4:category:CATEGORY_DEPTH",
                "4:openingExpiry:EXPIRY_REQUIRED");
        assertThat(api.get("/api/v1/products", token).body().path("items")).isEmpty();

        StringBuilder good = new StringBuilder(header);
        for (int i = 1; i <= 1000; i++) {
            good.append("Товар ").append(i).append(';').append(i % 2 == 0 ? "Бакалея" : "Молочные/Молоко").append(";шт;")
                    .append(50 + i % 10).append(".00;").append(i % 2 == 0 ? "нет;;" : "да;10;")
                    .append("IMP-").append(i).append(';').append(i % 3 == 0 ? "" : "5").append(';')
                    .append(i % 3 == 0 ? "" : "20.5").append(';').append(i % 2 == 0 || i % 3 == 0 ? "" : expiry).append('\n');
        }
        byte[] bytes = good.toString().getBytes(StandardCharsets.UTF_8);
        var dry = api.upload("/api/v1/products/import?dryRun=true", token, "good.csv", bytes);
        assertThat(dry.status()).as(dry.raw()).isEqualTo(200);
        assertThat(dry.body().path("dryRun").asBoolean()).isTrue();
        assertThat(api.get("/api/v1/products", token).body().path("items")).isEmpty();

        long started = System.nanoTime();
        var imported = api.upload("/api/v1/products/import", token, "good.csv", bytes);
        long seconds = Duration.ofNanos(System.nanoTime() - started).toSeconds();
        assertThat(imported.status()).as(imported.raw()).isEqualTo(200);
        assertThat(seconds).isLessThanOrEqualTo(60);
        assertThat(imported.body().path("products").asInt()).isEqualTo(1000);
        assertThat(imported.body().path("openingBalances").asInt()).isEqualTo(667);
        assertThat(jdbc.queryForObject("select count(*) from product where store_id = ?", Long.class, owner.storeId()))
                .isEqualTo(1000);
        assertThat(jdbc.queryForObject("select count(*) from category where store_id = ?", Long.class, owner.storeId()))
                .isEqualTo(3);
        assertThat(jdbc.queryForObject("select sum(qty_on_hand) from product_stock where store_id = ?", BigDecimal.class,
                owner.storeId())).isEqualByComparingTo("3335");
        assertThat(jdbc.queryForObject("select count(*) from batch where store_id = ? and source_type = 'OPENING_BALANCE'",
                Long.class, owner.storeId())).isEqualTo(667);
        // Повтор того же файла: штрихкоды уже заняты — ничего не создаётся
        var repeat = api.upload("/api/v1/products/import", token, "good.csv", bytes);
        assertThat(repeat.code()).isEqualTo("IMPORT_INVALID");
        assertThat(repeat.body().path("params").path("errorCount").asInt()).isEqualTo(1000);
        var template = api.get("/api/v1/products/import/template", token);
        assertThat(template.status()).isEqualTo(200);
    }

    // ------------------------------------------------------------------ инварианты и параллельность

    @Test
    void parallelWriteOffAndCountOfOneProductStayConsistent() throws Exception {
        var owner = api.registerStore(ApiClient.uniqueLogin("par"));
        String token = owner.accessToken();
        long water = product(token, "Вода", false);
        long batchId = receive(token, water, "20", "10", null);
        List<Callable<Integer>> tasks = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            tasks.add(() -> writeOff(token, batchId, "2", "DAMAGED", null).status());
            tasks.add(() -> adjust(token, water, "15", "SHORTAGE", Map.of()).status());
        }
        try (var pool = Executors.newFixedThreadPool(6)) {
            for (var future : pool.invokeAll(tasks)) {
                assertThat(future.get()).isIn(201, 409);
            }
        }
        assertInvariants(owner.storeId());
    }

    @Test
    void AC_INV_01_randomDocumentsKeepBatchesEqualToMovements() {
        var owner = api.registerStore(ApiClient.uniqueLogin("inv01.full"));
        String token = owner.accessToken();
        long[] products = {product(token, "А", false), product(token, "Б", false), product(token, "В", true)};
        Random random = new Random(20261205);
        List<Long> writeOffs = new ArrayList<>();
        for (int step = 0; step < 60; step++) {
            int p = random.nextInt(products.length);
            long productId = products[p];
            switch (random.nextInt(5)) {
                case 0, 1 -> receive(token, productId, Integer.toString(1 + random.nextInt(15)),
                        (1 + random.nextInt(90)) + "." + random.nextInt(10), p == 2 ? today().plusDays(3 + random.nextInt(30)) : null);
                case 2 -> {
                    JsonNode batches = api.get("/api/v1/products/" + productId + "/batches", token).body();
                    if (!batches.isEmpty()) {
                        JsonNode b = batches.get(random.nextInt(batches.size()));
                        int qty = Math.max(1, new BigDecimal(b.path("qtyOnHand").asString()).intValue() / 2);
                        var r = writeOff(token, b.path("id").asLong(), Integer.toString(qty), "DAMAGED", null);
                        assertThat(r.status()).as(r.raw()).isEqualTo(201);
                        writeOffs.add(r.body().path("id").asLong());
                    }
                }
                case 3 -> {
                    if (!writeOffs.isEmpty()) {
                        long id = writeOffs.remove(random.nextInt(writeOffs.size()));
                        assertThat(api.send("POST", "/api/v1/write-offs/" + id + "/reverse", token, null, key()).status())
                                .isEqualTo(201);
                    }
                }
                default -> {
                    int counted = random.nextInt(25);
                    Map<String, Object> extra = p == 2 ? Map.of("expiryDate", today().plusDays(7).toString(),
                            "unitCost", "10") : Map.of("unitCost", "10");
                    var r = adjust(token, productId, Integer.toString(counted), "RECOUNT", extra);
                    assertThat(r.status()).as(r.raw()).isEqualTo(201);
                }
            }
        }
        assertInvariants(owner.storeId());
    }

    private void assertInvariants(long storeId) {
        assertThat(jdbc.queryForObject("""
                select count(*) from batch b where b.store_id = ? and b.qty_on_hand <>
                  (select coalesce(sum(m.qty_delta), 0) from stock_movement m where m.batch_id = b.id)""",
                Long.class, storeId)).isZero();
        assertThat(jdbc.queryForObject("""
                select count(*) from product_stock s where s.store_id = ? and s.qty_on_hand <>
                  (select coalesce(sum(b.qty_on_hand), 0) from batch b where b.product_id = s.product_id)""",
                Long.class, storeId)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from batch where store_id = ? and qty_on_hand < 0",
                Long.class, storeId)).isZero();
    }
}
