package kg.groceryerp.expenses;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;
import kg.groceryerp.expenses.application.RecurringExpenseService;
import kg.groceryerp.support.ApiClient;
import kg.groceryerp.support.ApiIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/** Повторяющиеся расходы по шаблону (Sprint 10): AC-EXPN-06, FR-166, D-064. */
class RecurringExpenseIT extends ApiIntegrationTest {

    private static final ZoneId BISHKEK = ZoneId.of("Asia/Bishkek");

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    RecurringExpenseService recurring;

    private LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), BISHKEK);
    }

    private long category(String token, String name) {
        for (JsonNode c : api.get("/api/v1/expense-categories", token).body()) {
            if (c.path("name").asString().equals(name)) {
                return c.path("id").asLong();
            }
        }
        throw new AssertionError("Категория не найдена: " + name);
    }

    private int generated(long templateId) {
        return jdbc.queryForObject("select count(*) from expense where recurring_expense_id = ?", Integer.class, templateId);
    }

    @Test
    void AC_EXPN_06_rentIsCreatedOnFirstDayAt0010AndNotDuplicated() {
        var owner = api.registerStore(ApiClient.uniqueLogin("expn06"));
        String login = owner.me().path("login").asString();
        long rent = category(owner.accessToken(), "Аренда");
        var created = api.post("/api/v1/recurring-expenses", owner.accessToken(), Map.of("categoryId", rent,
                "amount", "20000.00", "paymentMethod", "TRANSFER", "dayOfMonth", 1, "comment", "Аренда помещения"));
        assertThat(created.status()).as(created.raw()).isEqualTo(201);
        long id = created.body().path("id").asLong();
        assertThat(created.body().path("categoryName").asString()).isEqualTo("Аренда");
        assertThat(created.body().path("active").asBoolean()).isTrue();

        // День 1 этого месяца уже прошёл: задним числом расход не создаётся (D-064)
        recurring.nightly();
        assertThat(generated(id)).isZero();

        // 1-е число следующего месяца, 00:10 Asia/Bishkek
        LocalDate first = today().plusMonths(1).withDayOfMonth(1);
        clock.advance(Duration.between(clock.instant(), first.atTime(0, 10).atZone(BISHKEK).toInstant()));
        recurring.nightly();
        assertThat(generated(id)).isEqualTo(1);
        var row = jdbc.queryForMap("select expense_date, amount, payment_method, comment from expense"
                + " where recurring_expense_id = ?", id);
        assertThat(row.get("expense_date").toString()).isEqualTo(first.toString());
        assertThat(row.get("amount").toString()).isEqualTo("20000.00");
        assertThat(row.get("payment_method")).isEqualTo("TRANSFER");

        // Повторный запуск в тот же день и позже в этом месяце — без дублей
        recurring.nightly();
        clock.advance(Duration.ofDays(3));
        recurring.nightly();
        assertThat(generated(id)).isEqualTo(1);

        String token = api.loginOk(login, ApiClient.STRONG_PASSWORD).accessToken();
        JsonNode list = api.get("/api/v1/recurring-expenses", token).body();
        assertThat(list.get(0).path("lastGeneratedFor").asString()).isEqualTo(first.toString());
        JsonNode expenses = api.get("/api/v1/expenses?from=" + first + "&to=" + first, token).body().path("items");
        assertThat(expenses.size()).isEqualTo(1);
        assertThat(expenses.get(0).path("recurringExpenseId").asLong()).isEqualTo(id);
        assertThat(jdbc.queryForObject("select count(*) from audit_log where event_type = 'EXPENSE_CHANGED'"
                + " and entity_id = ? and user_id is null", Integer.class, expenses.get(0).path("id").asLong())).isEqualTo(1);
    }

    @Test
    void deactivatedTemplateCreatesNothingAndValidationWorks() {
        var owner = api.registerStore(ApiClient.uniqueLogin("expn.tpl"));
        String token = owner.accessToken();
        long rent = category(token, "Аренда");
        Map<String, Object> body = new HashMap<>(Map.of("categoryId", rent, "amount", "100.00",
                "paymentMethod", "CASH", "dayOfMonth", 29));
        assertThat(api.post("/api/v1/recurring-expenses", token, body).code()).isEqualTo("VALIDATION_RANGE");
        body.put("dayOfMonth", 1);
        body.put("amount", "0");
        assertThat(api.post("/api/v1/recurring-expenses", token, body).code()).isEqualTo("VALIDATION_AMOUNT");
        body.put("amount", "100.00");
        var created = api.post("/api/v1/recurring-expenses", token, body);
        long id = created.body().path("id").asLong();

        body.put("amount", "150.00");
        body.put("active", true);
        body.put("version", created.body().path("version").asLong());
        var updated = api.put("/api/v1/recurring-expenses/" + id, token, body);
        assertThat(updated.status()).as(updated.raw()).isEqualTo(200);
        assertThat(updated.body().path("amount").asString()).isEqualTo("150.00");
        assertThat(api.put("/api/v1/recurring-expenses/" + id, token, body).code()).isEqualTo("VERSION_CONFLICT");

        assertThat(api.send("DELETE", "/api/v1/recurring-expenses/" + id, token, null, Map.of()).status()).isEqualTo(204);
        assertThat(api.get("/api/v1/recurring-expenses", token).body().get(0).path("active").asBoolean()).isFalse();

        LocalDate first = today().plusMonths(1).withDayOfMonth(1);
        clock.advance(Duration.between(clock.instant(), first.atTime(0, 10).atZone(BISHKEK).toInstant()));
        recurring.nightly();
        assertThat(generated(id)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from audit_log where event_type = 'RECURRING_EXPENSE_CHANGED'"
                + " and entity_id = ?", Integer.class, id)).isEqualTo(3);
    }
}
