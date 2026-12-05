package kg.groceryerp.expiration;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import kg.groceryerp.expiration.application.ExpiryService;
import kg.groceryerp.support.ApiClient;
import kg.groceryerp.support.ApiIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/**
 * Сроки и риск (Sprint 8): AC-EXP-02–06, AC-RISK-01, 05, 06, 07 через API; центр действий и отметки (FR-143);
 * ночной пересчёт и кнопка «Пересчитать» (FR-144).
 */
class ExpiryIT extends ApiIntegrationTest {

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ExpiryService expiry;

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

    private void sell(String token, long productId, String qty, String price, String total) {
        Map<String, Object> line = Map.of("productId", productId, "quantity", qty, "clientUnitPrice", price);
        var response = api.send("POST", "/api/v1/sales", token, Map.of("lines", List.of(line), "paymentMethod", "CARD",
                "clientTotal", total), key());
        assertThat(response.status()).as(response.raw()).isEqualTo(201);
    }

    /** История продаж задним числом: первая приёмка 60 дней назад и {@code qty} проданных единиц три дня назад. */
    private void history(ApiClient.Session owner, long productId, int qty) {
        jdbc.update("UPDATE product_stock SET first_receipt_date = ? WHERE store_id = ? AND product_id = ?",
                java.sql.Date.valueOf(today().minusDays(60)), owner.storeId(), productId);
        LocalDate day = today().minusDays(3);
        Long saleId = jdbc.queryForObject("""
                INSERT INTO sale (store_id, number, cashier_id, payment_method, gross_amount, discount_amount,
                                  total_amount, cost_amount, business_date, posted_at)
                VALUES (?, 900001, ?, 'CARD', 0, 0, 0, 0, ?, now()) RETURNING id""", Long.class,
                owner.storeId(), owner.userId(), java.sql.Date.valueOf(day));
        jdbc.update("""
                INSERT INTO sale_item (store_id, sale_id, line_no, product_id, product_name, unit, quantity, base_price,
                                       gross_amount, line_discount_amount, receipt_discount_amount, markdown_amount,
                                       total_amount, unit_cost, cost_amount, business_date)
                VALUES (?, ?, 1, ?, 'История', 'PCS', ?, 1, ?, 0, 0, 0, ?, 0, 0, ?)""",
                owner.storeId(), saleId, productId, qty, qty, qty, java.sql.Date.valueOf(day));
    }

    private static JsonNode batchIn(JsonNode list, long batchId) {
        for (JsonNode node : list) {
            JsonNode batch = node.has("batch") ? node.path("batch") : node;
            if (batch.path("batchId").asLong() == batchId) {
                return node;
            }
        }
        throw new AssertionError("batch " + batchId + " not found in " + list);
    }

    @Test
    void AC_RISK_01_05_06_riskWithExplanationAndNoMoneyForStaff() {
        var owner = api.registerStore(ApiClient.uniqueLogin("risk01"));
        var staff = api.createActiveStaff(owner, ApiClient.uniqueLogin("risk01.staff"));
        long kefir = product(owner.accessToken(), "Кефир", "55.00");
        long batch = receive(owner.accessToken(), kefir, "10", "40.0000", today().plusDays(2));
        history(owner, kefir, 56); // D = 56 / 28 = 2

        JsonNode risk = batchIn(api.get("/api/v1/expiry/risk", owner.accessToken()).body().path("batches"), batch);
        assertThat(risk.path("sellDays").asInt()).isEqualTo(3);
        assertThat(risk.path("dailyDemand").asString()).isEqualTo("2.0000");
        assertThat(risk.path("expectedSold").asString()).isEqualTo("6.000");
        assertThat(risk.path("riskQty").asString()).isEqualTo("4.000");
        assertThat(risk.path("valueAtCost").asString()).isEqualTo("160.00");
        assertThat(risk.path("valueAtRetail").asString()).isEqualTo("220.00");
        assertThat(risk.path("level").asString()).isEqualTo("CRITICAL");
        assertThat(risk.path("recommendedActions").get(0).asString()).isEqualTo("MARKDOWN");
        JsonNode explanation = risk.path("explanation");
        assertThat(explanation.path("code").asString()).isEqualTo("AT_RISK");
        assertThat(explanation.path("params").path("periodDays").asString()).isEqualTo("28");
        assertThat(explanation.path("params").path("valueAtCost").asString()).isEqualTo("160.00");

        // AC-RISK-06, AC-EXP-06: STAFF видит уровни и количества, но не деньги
        var staffRisk = api.get("/api/v1/expiry/risk", staff.accessToken());
        assertThat(staffRisk.status()).isEqualTo(200);
        assertThat(staffRisk.raw()).doesNotContain("valueAtCost", "valueAtRetail", "avgCost");
        JsonNode staffBatch = batchIn(staffRisk.body().path("batches"), batch);
        assertThat(staffBatch.path("riskQty").asString()).isEqualTo("4.000");
        assertThat(api.get("/api/v1/expiry/batches", staff.accessToken()).raw()).doesNotContain("valueAtCost");
        assertThat(api.get("/api/v1/expiry/risk/summary", staff.accessToken()).status()).isEqualTo(403);

        JsonNode summary = api.get("/api/v1/expiry/risk/summary", owner.accessToken()).body();
        assertThat(summary.path("atRiskValueAtCost").asString()).isEqualTo("160.00");
        assertThat(api.get("/api/v1/expiry/risk?level=HIGH", owner.accessToken()).body().path("batches").size()).isZero();
    }

    @Test
    void AC_EXP_02_03_05_listsFollowThresholdsAndExpiredGetsWriteOff() {
        var owner = api.registerStore(ApiClient.uniqueLogin("exp05"));
        String token = owner.accessToken();
        long milk = product(token, "Молоко", "60.00");
        long soon = receive(token, milk, "5", "30.0000", today().plusDays(1));
        long later = receive(token, milk, "5", "30.0000", today().plusDays(4));

        JsonNode lists = api.get("/api/v1/expiry/batches", token).body();
        assertThat(lists.path("thresholds").path("t1Days").asInt()).isEqualTo(3);
        assertThat(groupOf(lists, soon)).isEqualTo("CRITICAL");
        assertThat(groupOf(lists, later)).isEqualTo("HIGH");
        // Нет продаж: всё под риском, объяснение «нет продаж» (AC-RISK-03)
        JsonNode risk = batchIn(api.get("/api/v1/expiry/risk", token).body().path("batches"), soon);
        assertThat(risk.path("explanation").path("code").asString()).isEqualTo("NO_SALES");

        // AC-EXP-02: пороги изменены — группы пересчитаны при следующем открытии
        var settings = api.get("/api/v1/store", token).body();
        Map<String, Object> changed = new HashMap<>();
        settings.properties().forEach(e -> changed.put(e.getKey(), e.getValue()));
        changed.keySet().removeAll(List.of("id", "currency", "timeZone"));
        changed.put("expiryT1Days", 2);
        changed.put("expiryT2Days", 5);
        changed.put("expiryT3Days", 10);
        var saved = api.put("/api/v1/store", token, changed);
        assertThat(saved.status()).as(saved.raw()).isEqualTo(200);
        lists = api.get("/api/v1/expiry/batches", token).body();
        assertThat(groupOf(lists, soon)).isEqualTo("CRITICAL");
        assertThat(groupOf(lists, later)).isEqualTo("HIGH");
        assertThat(lists.path("thresholds").path("t2Days").asInt()).isEqualTo(5);

        // AC-EXP-05: в 00:05 через два дня партия «истёкшие» и не продаётся
        LocalDate expiryDay = today().plusDays(1);
        Duration toNextDay = Duration.between(clock.instant(),
                expiryDay.plusDays(1).atTime(0, 5).atZone(ZoneId.of("Asia/Bishkek")).toInstant());
        clock.advance(toNextDay);
        var owner2 = api.loginOk(owner.me().path("login").asString(), ApiClient.STRONG_PASSWORD);
        lists = api.get("/api/v1/expiry/batches", owner2.accessToken()).body();
        assertThat(groupOf(lists, soon)).isEqualTo("EXPIRED");
        JsonNode actions = api.get("/api/v1/expiry/actions", owner2.accessToken()).body().path("items");
        assertThat(batchIn(actions, soon).path("availableActions").get(0).asString()).isEqualTo("WRITE_OFF");
        expiry.nightly();
        assertThat(jdbc.queryForObject("select count(*) from batch_risk_event where batch_id = ?", Integer.class, later))
                .isEqualTo(1);
    }

    private static String groupOf(JsonNode lists, long batchId) {
        for (JsonNode group : lists.path("groups")) {
            for (JsonNode batch : group.path("batches")) {
                if (batch.path("batchId").asLong() == batchId) {
                    return group.path("group").asString();
                }
            }
        }
        return null;
    }

    @Test
    void AC_EXP_04_actionsAreMarkedWithLinksAndRolesAreChecked() {
        var owner = api.registerStore(ApiClient.uniqueLogin("exp04"));
        var staff = api.createActiveStaff(owner, ApiClient.uniqueLogin("exp04.staff"));
        String token = owner.accessToken();
        long yogurt = product(token, "Йогурт", "50.00");
        long batch = receive(token, yogurt, "6", "25.0000", today().plusDays(2));

        var early = api.post("/api/v1/expiry/actions", token, Map.of("batchId", batch, "action", "MARKDOWN"));
        assertThat(early.status()).isEqualTo(422);
        assertThat(early.code()).isEqualTo("EXPIRY_MARKDOWN_MISSING");
        assertThat(api.put("/api/v1/batches/" + batch + "/markdown", token, Map.of("price", "35.00")).status())
                .isEqualTo(200);
        var marked = api.post("/api/v1/expiry/actions", token, Map.of("batchId", batch, "action", "MARKDOWN"));
        assertThat(marked.status()).as(marked.raw()).isEqualTo(201);
        assertThat(marked.body().path("levelAtAction").asString()).isEqualTo("CRITICAL");
        assertThat(marked.body().path("doneBy").path("id").asLong()).isEqualTo(owner.userId());
        assertThat(api.post("/api/v1/expiry/actions", token, Map.of("batchId", batch, "action", "MARKDOWN")).status())
                .isEqualTo(200);
        JsonNode item = batchIn(api.get("/api/v1/expiry/actions", token).body().path("items"), batch);
        assertThat(item.path("done").get(0).path("action").asString()).isEqualTo("MARKDOWN");
        assertThat(jdbc.queryForObject("select count(*) from audit_log where event_type = 'EXPIRY_ACTION_DONE'"
                + " and store_id = ?", Integer.class, owner.storeId())).isEqualTo(1);

        // STAFF: только «выложить вперёд»
        JsonNode staffItem = batchIn(api.get("/api/v1/expiry/actions", staff.accessToken()).body().path("items"), batch);
        assertThat(staffItem.path("availableActions").size()).isEqualTo(1);
        assertThat(staffItem.path("availableActions").get(0).asString()).isEqualTo("MOVE_FRONT");
        assertThat(api.post("/api/v1/expiry/actions", staff.accessToken(), Map.of("batchId", batch, "action", "MARKDOWN"))
                .status()).isEqualTo(403);
        assertThat(api.post("/api/v1/expiry/actions", staff.accessToken(), Map.of("batchId", batch, "action", "MOVE_FRONT"))
                .status()).isEqualTo(201);

        // «Списать» — только со ссылкой на проведённое списание этой партии
        var noLink = api.post("/api/v1/expiry/actions", token, Map.of("batchId", batch, "action", "WRITE_OFF"));
        assertThat(noLink.code()).isEqualTo("VALIDATION_REQUIRED");
        var writeOff = api.send("POST", "/api/v1/write-offs", token, Map.of("lines", List.of(Map.of("batchId", batch,
                "quantity", "6", "reason", "SPOILED"))), key());
        assertThat(writeOff.status()).as(writeOff.raw()).isEqualTo(201);
        long writeOffId = writeOff.body().path("id").asLong();
        var wrong = api.post("/api/v1/expiry/actions", token, Map.of("batchId", batch, "action", "WRITE_OFF",
                "linkedDocType", "WRITE_OFF", "linkedDocId", writeOffId + 1000));
        assertThat(wrong.code()).isEqualTo("EXPIRY_ACTION_LINK_INVALID");
        // «Вернуть поставщику» — только списание с причиной RETURN_TO_SUPPLIER (D-063)
        var notReturn = api.post("/api/v1/expiry/actions", token, Map.of("batchId", batch,
                "action", "RETURN_TO_SUPPLIER", "linkedDocType", "WRITE_OFF", "linkedDocId", writeOffId));
        assertThat(notReturn.code()).isEqualTo("EXPIRY_ACTION_LINK_INVALID");
        var linked = api.post("/api/v1/expiry/actions", token, Map.of("batchId", batch, "action", "WRITE_OFF",
                "linkedDocType", "WRITE_OFF", "linkedDocId", writeOffId));
        assertThat(linked.status()).as(linked.raw()).isEqualTo(201);
        assertThat(linked.body().path("linkedDocId").asLong()).isEqualTo(writeOffId);
        // Партия списана целиком — в списках её больше нет
        assertThat(groupOf(api.get("/api/v1/expiry/batches", token).body(), batch)).isNull();
    }

    @Test
    void AC_RISK_07_savedCountsSalesAfterTheEventUpToTheRisk() {
        var owner = api.registerStore(ApiClient.uniqueLogin("risk07"));
        String token = owner.accessToken();
        long cheese = product(token, "Сыр", "70.00");
        long batch = receive(token, cheese, "4", "40.0000", today().plusDays(2));

        var first = api.post("/api/v1/expiry/recalculate", token, Map.of());
        assertThat(first.status()).as(first.raw()).isEqualTo(200);
        assertThat(first.body().path("newEvents").asInt()).isEqualTo(1);
        var again = api.post("/api/v1/expiry/recalculate", token, Map.of());
        assertThat(again.status()).isEqualTo(429);
        assertThat(again.code()).isEqualTo("RATE_LIMITED");
        assertThat(again.header("Retry-After")).isPresent();

        sell(token, cheese, "4", "70.00", "280.00");
        JsonNode saved = api.get("/api/v1/expiry/saved", token).body();
        assertThat(saved.path("total").asString()).isEqualTo("160.00");
        JsonNode row = saved.path("rows").get(0);
        assertThat(row.path("batchId").asLong()).isEqualTo(batch);
        assertThat(row.path("level").asString()).isEqualTo("CRITICAL");
        assertThat(row.path("riskQtyAtEvent").asString()).isEqualTo("4.000");
        assertThat(row.path("counted").asString()).isEqualTo("4.000");
        assertThat(api.get("/api/v1/expiry/saved", api.createActiveStaff(owner, ApiClient.uniqueLogin("risk07.s"))
                .accessToken()).status()).isEqualTo(403);

        // Событие того же уровня повторно не пишется
        expiry.nightly();
        assertThat(jdbc.queryForObject("select count(*) from batch_risk_event where batch_id = ?", Integer.class, batch))
                .isEqualTo(1);
    }

    @Test
    void returnToSupplierIsWriteOffWithItsReason() {
        var owner = api.registerStore(ApiClient.uniqueLogin("rts"));
        String token = owner.accessToken();
        long yogurt = product(token, "Йогурт", "45.00");
        long batch = receive(token, yogurt, "5", "30.0000", today().plusDays(1));
        var noLink = api.post("/api/v1/expiry/actions", token, Map.of("batchId", batch, "action", "RETURN_TO_SUPPLIER"));
        assertThat(noLink.code()).isEqualTo("VALIDATION_REQUIRED");
        var writeOff = api.send("POST", "/api/v1/write-offs", token, Map.of("lines", List.of(Map.of("batchId", batch,
                "quantity", "5", "reason", "RETURN_TO_SUPPLIER"))), key());
        assertThat(writeOff.status()).as(writeOff.raw()).isEqualTo(201);
        var marked = api.post("/api/v1/expiry/actions", token, Map.of("batchId", batch, "action", "RETURN_TO_SUPPLIER",
                "linkedDocType", "WRITE_OFF", "linkedDocId", writeOff.body().path("id").asLong()));
        assertThat(marked.status()).as(marked.raw()).isEqualTo(201);
        assertThat(marked.body().path("action").asString()).isEqualTo("RETURN_TO_SUPPLIER");
    }
}
