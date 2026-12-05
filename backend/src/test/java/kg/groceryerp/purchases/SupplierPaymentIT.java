package kg.groceryerp.purchases;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import kg.groceryerp.support.ApiClient;
import kg.groceryerp.support.ApiIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/** Статус оплаты приёмок и история закупок у поставщика (Sprint 10): AC-SUP-06, AC-SUP-07, FR-045, FR-046. */
class SupplierPaymentIT extends ApiIntegrationTest {

    @Autowired
    JdbcTemplate jdbc;

    private LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), ZoneId.of("Asia/Bishkek"));
    }

    private long supplier(String token, String name) {
        var response = api.post("/api/v1/suppliers", token, Map.of("name", name));
        assertThat(response.status()).as(response.raw()).isEqualTo(201);
        return response.body().path("supplier").path("id").asLong();
    }

    private long product(String token, String name) {
        var response = api.post("/api/v1/products", token, Map.of("name", name, "unit", "PCS",
                "retailPrice", "200.00", "trackExpiry", false));
        assertThat(response.status()).as(response.raw()).isEqualTo(201);
        return response.body().path("id").asLong();
    }

    /** Проведённая приёмка на {@code qty × 100,0000}: сумма документа — qty × 100,00. */
    private long received(String token, long supplierId, long productId, int qty) {
        var draft = api.post("/api/v1/purchases", token, Map.of("supplierId", supplierId,
                "lines", List.of(Map.of("productId", productId, "quantity", Integer.toString(qty), "unitCost", "100.0000"))));
        assertThat(draft.status()).as(draft.raw()).isEqualTo(201);
        long id = draft.body().path("id").asLong();
        var posted = api.send("POST", "/api/v1/purchases/" + id + "/post", token, Map.of(),
                Map.of("Idempotency-Key", UUID.randomUUID().toString()));
        assertThat(posted.status()).as(posted.raw()).isEqualTo(200);
        return id;
    }

    private ApiClient.Response pay(String token, long id, String status) {
        return api.send("PATCH", "/api/v1/purchases/" + id + "/payment-status", token, Map.of("status", status), Map.of());
    }

    @Test
    void AC_SUP_06_unpaidTotalExcludesPaidPurchase() {
        var owner = api.registerStore(ApiClient.uniqueLogin("sup06"));
        String token = owner.accessToken();
        long supplier = supplier(token, "Молочный двор");
        long milk = product(token, "Молоко");
        received(token, supplier, milk, 10);
        long second = received(token, supplier, milk, 20);
        received(token, supplier, milk, 5);

        var paid = pay(token, second, "PAID");
        assertThat(paid.status()).as(paid.raw()).isEqualTo(200);
        assertThat(paid.body().path("paymentStatus").asString()).isEqualTo("PAID");
        assertThat(jdbc.queryForObject("select paid_at is not null from purchase where id = ?", Boolean.class, second))
                .isTrue();

        JsonNode history = api.get("/api/v1/suppliers/" + supplier + "/purchases", token).body();
        assertThat(history.path("unpaidTotal").asString()).isEqualTo("1500.00");
        assertThat(history.path("unpaidCount").asInt()).isEqualTo(2);

        // Повторная отметка ничего не меняет и не пишет в журнал; снятие отметки возвращает долг
        assertThat(pay(token, second, "PAID").status()).isEqualTo(200);
        assertThat(jdbc.queryForObject("select count(*) from audit_log where event_type = 'PURCHASE_PAYMENT_CHANGED'"
                + " and entity_id = ?", Integer.class, second)).isEqualTo(1);
        assertThat(pay(token, second, "UNPAID").body().path("paymentStatus").asString()).isEqualTo("UNPAID");
        assertThat(api.get("/api/v1/suppliers/" + supplier + "/purchases", token).body().path("unpaidTotal").asString())
                .isEqualTo("3500.00");
    }

    @Test
    void paymentStatusOnlyForPostedPurchasesAndNotForStaff() {
        var owner = api.registerStore(ApiClient.uniqueLogin("sup.pay"));
        String token = owner.accessToken();
        long supplier = supplier(token, "Хлебозавод");
        long bread = product(token, "Хлеб");
        var draft = api.post("/api/v1/purchases", token, Map.of("supplierId", supplier,
                "lines", List.of(Map.of("productId", bread, "quantity", "1", "unitCost", "10.0000"))));
        long draftId = draft.body().path("id").asLong();
        assertThat(draft.body().path("paymentStatus").isNull()).isTrue();
        assertThat(pay(token, draftId, "PAID").code()).isEqualTo("DOCUMENT_NOT_POSTED");
        assertThat(api.send("PATCH", "/api/v1/purchases/" + draftId + "/payment-status", token, Map.of(), Map.of()).code())
                .isEqualTo("VALIDATION_REQUIRED");

        long posted = received(token, supplier, bread, 1);
        var staff = api.createActiveStaff(owner, ApiClient.uniqueLogin("sup.pay.staff"));
        var perms = api.put("/api/v1/users/" + staff.userId() + "/permissions", token,
                Map.of("permissions", List.of("purchase.receive")));
        assertThat(perms.status()).isEqualTo(200);
        String staffToken = api.loginOk(staff.me().path("login").asString(), ApiClient.STRONG_PASSWORD).accessToken();
        JsonNode asStaff = api.get("/api/v1/purchases/" + posted, staffToken).body();
        assertThat(asStaff.has("paymentStatus") && !asStaff.path("paymentStatus").isNull()).isFalse();
        assertThat(api.get("/api/v1/purchases/" + posted, token).body().path("paymentStatus").asString()).isEqualTo("UNPAID");
    }

    @Test
    void AC_SUP_07_historyShowsPurchasesOfPeriodWithDateAndTotal() {
        var owner = api.registerStore(ApiClient.uniqueLogin("sup07"));
        String token = owner.accessToken();
        long supplier = supplier(token, "Овощная база");
        long other = supplier(token, "Другой");
        long potato = product(token, "Картофель");
        long first = received(token, supplier, potato, 3);
        long second = received(token, supplier, potato, 4);
        received(token, other, potato, 50);

        JsonNode history = api.get("/api/v1/suppliers/" + supplier + "/purchases?from=" + today().withDayOfMonth(1)
                + "&to=" + today(), token).body();
        assertThat(history.path("supplierName").asString()).isEqualTo("Овощная база");
        assertThat(history.path("purchases").valueStream().map(p -> p.path("id").asLong()).toList())
                .containsExactlyInAnyOrder(first, second);
        assertThat(history.path("purchases").valueStream().map(p -> p.path("businessDate").asString()).distinct().toList())
                .containsExactly(today().toString());
        assertThat(history.path("purchases").valueStream().map(p -> p.path("totalAmount").asString()).toList())
                .containsExactlyInAnyOrder("300.00", "400.00");
        assertThat(history.path("total").asString()).isEqualTo("700.00");

        // Период без приёмок — пусто, но неоплаченное за всё время остаётся
        JsonNode empty = api.get("/api/v1/suppliers/" + supplier + "/purchases?from=2020-01-01&to=2020-01-31", token).body();
        assertThat(empty.path("purchases").size()).isZero();
        assertThat(empty.path("total").asString()).isEqualTo("0.00");
        assertThat(empty.path("unpaidTotal").asString()).isEqualTo("700.00");
        assertThat(api.get("/api/v1/suppliers/999999999/purchases", token).code()).isEqualTo("NOT_FOUND");
    }
}
