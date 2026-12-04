package kg.groceryerp.expenses;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import kg.groceryerp.support.ApiClient;
import kg.groceryerp.support.ApiIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/** Расходы (Sprint 6): AC-EXPN-01, 02, 03, 05; мягкое удаление; стандартные категории при регистрации (D-060). */
class ExpenseIT extends ApiIntegrationTest {

    @Autowired
    JdbcTemplate jdbc;

    private LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), ZoneId.of("Asia/Bishkek"));
    }

    private long category(String token, String name) {
        for (JsonNode c : api.get("/api/v1/expense-categories", token).body()) {
            if (c.path("name").asString().equals(name)) {
                return c.path("id").asLong();
            }
        }
        throw new AssertionError("Категория не найдена: " + name);
    }

    private static Map<String, Object> expense(LocalDate date, long categoryId, String amount) {
        return new HashMap<>(Map.of("expenseDate", date.toString(), "categoryId", categoryId, "amount", amount,
                "paymentMethod", "CASH"));
    }

    @Test
    void registrationCreatesSixStandardCategoriesThatCannotBeChanged() {
        var owner = api.registerStore(ApiClient.uniqueLogin("exp.std"));
        JsonNode list = api.get("/api/v1/expense-categories", owner.accessToken()).body();
        assertThat(list.size()).isEqualTo(6);
        assertThat(list.valueStream().map(c -> c.path("name").asString()).toList())
                .containsExactlyInAnyOrder("Аренда", "Зарплата", "Коммунальные услуги", "Транспорт", "Налоги и сборы",
                        "Прочее");
        assertThat(list.valueStream().allMatch(c -> c.path("system").asBoolean() && c.path("active").asBoolean())).isTrue();
    }

    @Test
    void AC_EXPN_01_amountMustBePositiveAndAtMostTenMillion() {
        var owner = api.registerStore(ApiClient.uniqueLogin("exp01"));
        String token = owner.accessToken();
        long rent = category(token, "Аренда");
        for (String amount : List.of("0", "-5.00", "10000000.01", "12.345", "abc")) {
            var response = api.post("/api/v1/expenses", token, expense(today(), rent, amount));
            assertThat(response.status()).as(amount).isEqualTo(400);
            assertThat(response.code()).as(amount).isEqualTo("VALIDATION_AMOUNT");
        }
        assertThat(api.post("/api/v1/expenses", token, expense(today(), rent, "10000000.00")).status()).isEqualTo(201);
        assertThat(api.post("/api/v1/expenses", token, expense(today().plusDays(1), rent, "1.00")).code())
                .isEqualTo("VALIDATION_RANGE");
        Map<String, Object> missing = expense(today(), rent, "1.00");
        missing.remove("paymentMethod");
        assertThat(api.post("/api/v1/expenses", token, missing).code()).isEqualTo("VALIDATION_REQUIRED");
    }

    @Test
    void AC_EXPN_02_totalsByCategoryAndInPnlForTheMonth() {
        var owner = api.registerStore(ApiClient.uniqueLogin("exp02"));
        String token = owner.accessToken();
        LocalDate monthStart = today().minusMonths(1).withDayOfMonth(1);
        LocalDate monthEnd = monthStart.plusMonths(1).minusDays(1);
        long rent = category(token, "Аренда");
        long salary = category(token, "Зарплата");
        assertThat(api.post("/api/v1/expenses", token, expense(monthStart, rent, "5000.00")).status()).isEqualTo(201);
        assertThat(api.post("/api/v1/expenses", token, expense(monthStart.plusDays(14), salary, "3000.00")).status())
                .isEqualTo(201);
        // Расход вне периода в итоги не попадает
        assertThat(api.post("/api/v1/expenses", token, expense(monthEnd.plusDays(1), rent, "999.00")).status())
                .isEqualTo(201);

        String period = "?from=" + monthStart + "&to=" + monthEnd;
        JsonNode list = api.get("/api/v1/expenses" + period, token).body();
        assertThat(list.path("items").size()).isEqualTo(2);
        assertThat(list.path("total").asString()).isEqualTo("8000.00");
        assertThat(list.path("byCategory").get(0).path("name").asString()).isEqualTo("Аренда");
        assertThat(list.path("byCategory").get(0).path("amount").asString()).isEqualTo("5000.00");
        assertThat(list.path("byCategory").get(1).path("amount").asString()).isEqualTo("3000.00");

        JsonNode pnl = api.get("/api/v1/reports/pnl" + period, token).body();
        assertThat(pnl.path("expenses").path("total").asString()).isEqualTo("8000.00");
        assertThat(pnl.path("expenses").path("byCategory").size()).isEqualTo(2);
        assertThat(pnl.path("operatingProfit").asString()).isEqualTo("-8000.00");
    }

    @Test
    void AC_EXPN_03_changeIsAuditedWithOldAndNewValue() {
        var owner = api.registerStore(ApiClient.uniqueLogin("exp03"));
        String token = owner.accessToken();
        long rent = category(token, "Аренда");
        JsonNode created = api.post("/api/v1/expenses", token, expense(today(), rent, "5000.00")).body();
        long id = created.path("id").asLong();

        Map<String, Object> change = expense(today(), rent, "5500.00");
        change.put("version", created.path("version").asLong());
        var updated = api.put("/api/v1/expenses/" + id, token, change);
        assertThat(updated.status()).as(updated.raw()).isEqualTo(200);
        assertThat(updated.body().path("amount").asString()).isEqualTo("5500.00");
        // Старая версия — конфликт
        assertThat(api.put("/api/v1/expenses/" + id, token, change).code()).isEqualTo("VERSION_CONFLICT");

        Map<String, Object> audit = jdbc.queryForMap("""
                select user_id, created_at, old_value->>'amount' as old_amount, new_value->>'amount' as new_amount
                from audit_log where event_type = 'EXPENSE_CHANGED' and entity_id = ? and old_value is not null
                order by id desc limit 1""", id);
        assertThat(audit.get("old_amount")).isEqualTo("5000.00");
        assertThat(audit.get("new_amount")).isEqualTo("5500.00");
        assertThat(((Number) audit.get("user_id")).longValue()).isEqualTo(owner.userId());
        assertThat(audit.get("created_at")).isNotNull();
    }

    @Test
    void deleteIsSoftAuditedAndRemovesFromTotals() {
        var owner = api.registerStore(ApiClient.uniqueLogin("exp.del"));
        String token = owner.accessToken();
        long rent = category(token, "Аренда");
        long id = api.post("/api/v1/expenses", token, expense(today(), rent, "700.00")).body().path("id").asLong();

        assertThat(api.send("DELETE", "/api/v1/expenses/" + id, token, null, Map.of()).status()).isEqualTo(204);
        assertThat(jdbc.queryForObject("select deleted_by from expense where id = ?", Long.class, id))
                .isEqualTo(owner.userId());
        assertThat(api.get("/api/v1/expenses", token).body().path("total").asString()).isEqualTo("0.00");
        assertThat(api.send("DELETE", "/api/v1/expenses/" + id, token, null, Map.of()).status()).isEqualTo(404);
        assertThat(jdbc.queryForObject("""
                select count(*) from audit_log where event_type = 'EXPENSE_CHANGED' and entity_id = ?
                  and new_value->>'deleted' = 'true' and old_value->>'amount' = '700.00'""", Long.class, id)).isEqualTo(1);
    }

    @Test
    void AC_EXPN_05_customCategoryIsUsableAndStandardCannotBeRemoved() {
        var owner = api.registerStore(ApiClient.uniqueLogin("exp05"));
        String token = owner.accessToken();
        var created = api.post("/api/v1/expense-categories", token, Map.of("name", "Охрана"));
        assertThat(created.status()).as(created.raw()).isEqualTo(201);
        long guard = created.body().path("id").asLong();
        assertThat(created.body().path("system").asBoolean()).isFalse();
        assertThat(api.post("/api/v1/expenses", token, expense(today(), guard, "1500.00")).status()).isEqualTo(201);
        assertThat(api.post("/api/v1/expense-categories", token, Map.of("name", "охрана")).code())
                .isEqualTo("CATEGORY_NAME_TAKEN");

        long rent = category(token, "Аренда");
        var removeStandard = api.send("DELETE", "/api/v1/expense-categories/" + rent, token, null, Map.of());
        assertThat(removeStandard.status()).isEqualTo(409);
        assertThat(removeStandard.code()).isEqualTo("EXPENSE_CATEGORY_SYSTEM");
        assertThat(api.put("/api/v1/expense-categories/" + rent, token, Map.of("name", "Аренда зала", "version", 0)).code())
                .isEqualTo("EXPENSE_CATEGORY_SYSTEM");

        // Своя категория в архиве: прошлые расходы остаются, новый с ней не записать
        assertThat(api.send("DELETE", "/api/v1/expense-categories/" + guard, token, null, Map.of()).status())
                .isEqualTo(200);
        assertThat(api.post("/api/v1/expenses", token, expense(today(), guard, "10.00")).code())
                .isEqualTo("CATEGORY_ARCHIVED");
        assertThat(api.get("/api/v1/expenses", token).body().path("total").asString()).isEqualTo("1500.00");
    }
}
