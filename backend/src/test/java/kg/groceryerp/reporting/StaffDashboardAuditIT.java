package kg.groceryerp.reporting;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import kg.groceryerp.support.ApiClient;
import kg.groceryerp.support.ApiIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/** Панель STAFF и журнал аудита (Sprint 10): AC-DASH-03, AC-AUD-03, AC-AUD-04, FR-173, FR-212. */
class StaffDashboardAuditIT extends ApiIntegrationTest {

    @Autowired
    JdbcTemplate jdbc;

    private LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), ZoneId.of("Asia/Bishkek"));
    }

    private static Map<String, String> key() {
        return Map.of("Idempotency-Key", UUID.randomUUID().toString());
    }

    private long product(String token, String name, boolean trackExpiry) {
        var response = api.post("/api/v1/products", token, Map.of("name", name, "unit", "PCS",
                "retailPrice", "50.00", "trackExpiry", trackExpiry));
        assertThat(response.status()).as(response.raw()).isEqualTo(201);
        return response.body().path("id").asLong();
    }

    private void receive(String token, long productId, String qty, LocalDate expiry) {
        Map<String, Object> line = new HashMap<>(Map.of("productId", productId, "quantity", qty, "unitCost", "30.0000"));
        if (expiry != null) {
            line.put("expiryDate", expiry.toString());
        }
        long id = api.post("/api/v1/purchases", token, Map.of("lines", List.of(line))).body().path("id").asLong();
        var posted = api.send("POST", "/api/v1/purchases/" + id + "/post", token,
                Map.of("confirmSuspiciousExpiry", true), key());
        assertThat(posted.status()).as(posted.raw()).isEqualTo(200);
    }

    private JsonNode sell(String token, long productId, String qty, String total) {
        var response = api.send("POST", "/api/v1/sales", token, Map.of("lines", List.of(Map.of("productId", productId,
                "quantity", qty, "clientUnitPrice", "50.00")), "paymentMethod", "CARD", "clientTotal", total), key());
        assertThat(response.status()).as(response.raw()).isEqualTo(201);
        return response.body();
    }

    private void giveBack(String token, JsonNode sale) {
        long item = jdbc.queryForObject("select id from sale_item where sale_id = ? and line_no = 1", Long.class,
                sale.path("id").asLong());
        var response = api.send("POST", "/api/v1/returns", token, Map.of("saleId", sale.path("id").asLong(),
                "lines", List.of(Map.of("saleItemId", item, "quantity", "1", "condition", "SALEABLE"))), key());
        assertThat(response.status()).as(response.raw()).isEqualTo(201);
    }

    /** Все строковые значения-деньги ищутся по именам полей: у панели STAFF такое поле одно. */
    private static void collectFieldNames(JsonNode node, Set<String> names) {
        if (node.isObject()) {
            node.propertyNames().forEach(name -> {
                names.add(name);
                collectFieldNames(node.path(name), names);
            });
        } else if (node.isArray()) {
            node.forEach(child -> collectFieldNames(child, names));
        }
    }

    @Test
    void AC_DASH_03_staffDashboardHasNoStoreMoneyOnlyOwnReceiptsToday() {
        var owner = api.registerStore(ApiClient.uniqueLogin("dash03"));
        String token = owner.accessToken();
        var staff = api.createActiveStaff(owner, ApiClient.uniqueLogin("dash03.staff"));
        long yogurt = product(token, "Йогурт", true);
        long water = product(token, "Вода", false);
        product(token, "Соль", false);
        receive(token, yogurt, "10", today().plusDays(1));
        receive(token, water, "20", null);

        sell(staff.accessToken(), water, "2", "100.00");
        sell(staff.accessToken(), water, "1", "50.00");
        sell(token, water, "4", "200.00");

        var response = api.get("/api/v1/dashboard/staff", staff.accessToken());
        assertThat(response.status()).as(response.raw()).isEqualTo(200);
        JsonNode body = response.body();
        assertThat(body.path("ownSaleCount").asLong()).isEqualTo(2);
        assertThat(body.path("ownRevenue").asString()).isEqualTo("150.00");
        assertThat(body.path("expiry").path("critical").asInt() + body.path("expiry").path("today").asInt()).isEqualTo(1);
        // «Соль» без остатка — мало на остатке; «Вода» без спроса за прошлые дни и с остатком — нет
        assertThat(body.path("lowStock").findValuesAsString("name")).contains("Соль").doesNotContain("Вода");
        assertThat(body.path("lowStockTotal").asInt()).isGreaterThanOrEqualTo(1);

        Set<String> names = new HashSet<>();
        collectFieldNames(body, names);
        assertThat(names).doesNotContain("revenue", "salesRevenue", "grossProfit", "cost", "avgCost", "costAmount",
                "valueAtCost", "valueAtRetail", "totalValue", "price", "retailPrice", "unitCost");
        assertThat(names.stream().filter(n -> n.toLowerCase().contains("revenue")).toList()).containsExactly("ownRevenue");

        // OWNER видит свою сумму на той же панели
        assertThat(api.get("/api/v1/dashboard/staff", token).body().path("ownRevenue").asString()).isEqualTo("200.00");
    }

    @Test
    void AC_AUD_03_staffGets403_AC_AUD_04_filterByUserAndTypeWithCursor() {
        var owner = api.registerStore(ApiClient.uniqueLogin("aud04"));
        String token = owner.accessToken();
        var nurlan = api.createActiveStaff(owner, ApiClient.uniqueLogin("aud04.nurlan"));
        long water = product(token, "Вода", false);
        receive(token, water, "20", null);
        giveBack(nurlan.accessToken(), sell(nurlan.accessToken(), water, "1", "50.00"));
        giveBack(nurlan.accessToken(), sell(nurlan.accessToken(), water, "1", "50.00"));
        giveBack(token, sell(token, water, "1", "50.00"));

        var forbidden = api.get("/api/v1/audit-log", nurlan.accessToken());
        assertThat(forbidden.status()).isEqualTo(403);
        assertThat(forbidden.code()).isEqualTo("ACCESS_DENIED");

        String filter = "/api/v1/audit-log?userId=" + nurlan.userId() + "&eventType=RETURN_POSTED&from=" + today()
                + "&to=" + today();
        JsonNode page = api.get(filter + "&size=1", token).body();
        List<JsonNode> all = new ArrayList<>();
        page.path("items").forEach(all::add);
        String cursor = page.path("nextCursor").asString();
        assertThat(cursor).isNotBlank();
        JsonNode second = api.get(filter + "&size=1&cursor=" + cursor, token).body();
        second.path("items").forEach(all::add);
        assertThat(second.path("nextCursor").isNull()).isTrue();

        assertThat(all).hasSize(2);
        assertThat(all).allSatisfy(e -> {
            assertThat(e.path("eventType").asString()).isEqualTo("RETURN_POSTED");
            assertThat(e.path("userId").asLong()).isEqualTo(nurlan.userId());
            assertThat(e.path("userName").asString()).isNotBlank();
        });
        assertThat(all.get(0).path("id").asLong()).isGreaterThan(all.get(1).path("id").asLong());

        // Без фильтра по пользователю — три возврата; новые сверху; и журнал приёмок
        JsonNode returns = api.get("/api/v1/audit-log?eventType=RETURN_POSTED", token).body().path("items");
        assertThat(returns.size()).isEqualTo(3);
        JsonNode purchases = api.get("/api/v1/audit-log?eventType=PURCHASE_POSTED", token).body().path("items");
        assertThat(purchases.size()).isEqualTo(1);

        assertThat(api.get("/api/v1/audit-log?eventType=NO_SUCH_EVENT", token).code()).isEqualTo("VALIDATION_FORMAT");
        assertThat(api.get("/api/v1/audit-log?cursor=not-a-cursor", token).status()).isEqualTo(400);
        assertThat(api.get("/api/v1/audit-log?size=101", token).code()).isEqualTo("VALIDATION_RANGE");
        assertThat(api.get("/api/v1/audit-log?from=" + today() + "&to=" + today().minusDays(1), token).code())
                .isEqualTo("VALIDATION_RANGE");
        // Будущий период пуст
        assertThat(api.get("/api/v1/audit-log?from=" + today().plusDays(1), token).body().path("items").size()).isZero();
    }
}
