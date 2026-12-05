package kg.groceryerp.shared.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import kg.groceryerp.support.ApiClient;
import kg.groceryerp.support.ApiIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * NFR-033, BR-122, SECURITY §3.2: два магазина; каждый маршрут с идентификатором вызывается владельцем
 * магазина A с id объекта магазина B → только 404, данные B не меняются. Тест падает, если появился
 * маршрут с {@code {id}}, для которого здесь не описано, чей id подставлять.
 */
class TenantIsolationIT extends ApiIntegrationTest {

    /** Корректные тела запросов: иначе валидация (400) сработала бы раньше поиска объекта. */
    static final Map<String, Object> BODIES = Map.ofEntries(
            Map.entry("PUT /api/v1/suppliers/{id}", Map.of("name", "Взлом", "version", 0)),
            Map.entry("PUT /api/v1/purchases/{id}", Map.of("supplierId", 1, "lines", List.of(), "version", 0)),
            Map.entry("PUT /api/v1/users/{id}", Map.of("fullName", "Взломщик")),
            Map.entry("PUT /api/v1/users/{id}/permissions", Map.of("permissions", List.of("stock.writeoff"))),
            Map.entry("PUT /api/v1/products/{id}", Map.of("name", "Взлом", "unit", "PCS", "retailPrice", "1.00",
                    "trackExpiry", true, "version", 0)),
            Map.entry("PUT /api/v1/categories/{id}", Map.of("name", "Взлом", "version", 0)),
            Map.entry("POST /api/v1/products/{id}/barcodes", Map.of("barcode", "HACK-1")),
            Map.entry("POST /api/v1/purchases/{id}/post", Map.of()),
            Map.entry("POST /api/v1/purchases/{id}/cancel", Map.of()),
            Map.entry("PUT /api/v1/stock-counts/{id}/lines", Map.of("lines", List.of(Map.of("productId", 1,
                    "countedQty", "1")))),
            Map.entry("POST /api/v1/stock-counts/{id}/post", Map.of("confirmChanged", true)),
            Map.entry("POST /api/v1/batches/{id}/block", Map.of("reason", "Взлом")),
            Map.entry("PUT /api/v1/batches/{id}/markdown", Map.of("price", "1.00")),
            Map.entry("PUT /api/v1/products/{id}/favorite", Map.of("favorite", true, "sortOrder", 1)),
            Map.entry("PUT /api/v1/expenses/{id}", Map.of("expenseDate", "2026-01-01", "categoryId", 1,
                    "amount", "1.00", "paymentMethod", "CASH", "version", 0)),
            Map.entry("PUT /api/v1/expense-categories/{id}", Map.of("name", "Взлом", "version", 0)),
            Map.entry("PUT /api/v1/purchase-orders/{id}", Map.of("supplierId", 1, "lines", List.of(), "version", 0)),
            Map.entry("PUT /api/v1/products/{id}/replenishment", Map.of("safetyDays", 1)),
            Map.entry("PATCH /api/v1/purchases/{id}/payment-status", Map.of("status", "PAID")),
            Map.entry("PUT /api/v1/recurring-expenses/{id}", Map.of("categoryId", 1, "amount", "1.00",
                    "paymentMethod", "CASH", "dayOfMonth", 1, "active", true, "version", 0)));

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    RequestMappingHandlerMapping mapping;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void NFR_033_foreignIdsAreNotFoundOnEveryRoute() {
        var ownerA = api.registerStore(ApiClient.uniqueLogin("store.a"));
        var ownerB = api.registerStore(ApiClient.uniqueLogin("store.b"));
        var staffB = api.createActiveStaff(ownerB, ApiClient.uniqueLogin("staff.b"));
        String nameBefore = jdbc.queryForObject("select full_name from app_user where id = ?", String.class, staffB.userId());
        long categoryB = api.post("/api/v1/categories", ownerB.accessToken(), Map.of("name", "Напитки")).body()
                .path("id").asLong();
        var productB = api.post("/api/v1/products", ownerB.accessToken(), Map.of("name", "Сок", "unit", "PCS",
                "retailPrice", "80.00", "categoryId", categoryB, "barcodes", List.of("SOK-B"))).body();
        long barcodeB = productB.path("barcodes").get(0).path("id").asLong();
        long supplierB = api.post("/api/v1/suppliers", ownerB.accessToken(), Map.of("name", "Поставщик B")).body()
                .path("supplier").path("id").asLong();
        long draftB = api.post("/api/v1/purchases", ownerB.accessToken(), Map.of("supplierId", supplierB,
                "lines", List.of(Map.of("productId", productB.path("id").asLong(), "quantity", "1",
                        "unitCost", "50.0000", "expiryDate", "2099-01-01")))).body().path("id").asLong();
        long postedB = api.post("/api/v1/purchases", ownerB.accessToken(), Map.of("supplierId", supplierB,
                "lines", List.of(Map.of("productId", productB.path("id").asLong(), "quantity", "3",
                        "unitCost", "50.0000", "expiryDate", "2099-01-01")))).body().path("id").asLong();
        var posted = api.send("POST", "/api/v1/purchases/" + postedB + "/post", ownerB.accessToken(),
                Map.of("confirmSuspiciousExpiry", true),
                Map.of("Idempotency-Key", java.util.UUID.randomUUID().toString()));
        assertThat(posted.status()).as(posted.raw()).isEqualTo(200);
        long batchB = posted.body().path("lines").get(0).path("batchId").asLong();
        var writeOff = api.send("POST", "/api/v1/write-offs", ownerB.accessToken(),
                Map.of("lines", List.of(Map.of("batchId", batchB, "quantity", "1", "reason", "DAMAGED"))),
                Map.of("Idempotency-Key", java.util.UUID.randomUUID().toString()));
        assertThat(writeOff.status()).as(writeOff.raw()).isEqualTo(201);
        long writeOffB = writeOff.body().path("id").asLong();
        var count = api.post("/api/v1/stock-counts", ownerB.accessToken(), Map.of("scopeType", "ALL"));
        assertThat(count.status()).as(count.raw()).isEqualTo(201);
        long countB = count.body().path("id").asLong();
        var sale = api.send("POST", "/api/v1/sales", ownerB.accessToken(),
                Map.of("lines", List.of(Map.of("productId", productB.path("id").asLong(), "quantity", "1",
                        "clientUnitPrice", "80.00")), "paymentMethod", "CARD", "clientTotal", "80.00"),
                Map.of("Idempotency-Key", java.util.UUID.randomUUID().toString()));
        assertThat(sale.status()).as(sale.raw()).isEqualTo(201);
        long saleItemB = jdbc.queryForObject("select id from sale_item where sale_id = ?", Long.class,
                sale.body().path("id").asLong());
        var returnB = api.send("POST", "/api/v1/returns", ownerB.accessToken(),
                Map.of("saleId", sale.body().path("id").asLong(), "lines", List.of(Map.of("saleItemId", saleItemB,
                        "quantity", "1", "condition", "SALEABLE"))),
                Map.of("Idempotency-Key", java.util.UUID.randomUUID().toString()));
        assertThat(returnB.status()).as(returnB.raw()).isEqualTo(201);
        // Возврат по чеку чужого магазина — 404, как и сам чек (BR-090, NFR-033)
        var foreignReturn = api.send("POST", "/api/v1/returns", ownerA.accessToken(),
                Map.of("saleId", sale.body().path("id").asLong(), "lines", List.of(Map.of("saleItemId", saleItemB,
                        "quantity", "1", "condition", "SALEABLE"))),
                Map.of("Idempotency-Key", java.util.UUID.randomUUID().toString()));
        assertThat(foreignReturn.code()).isEqualTo("NOT_FOUND");
        assertThat(api.get("/api/v1/returns", ownerA.accessToken()).body().path("items").size()).isZero();
        assertThat(api.get("/api/v1/sales/returnable?number=1", ownerA.accessToken()).code()).isEqualTo("NOT_FOUND");
        // Сроки: чужая партия не видна в списках и риске, отметка действия по ней — 404
        assertThat(api.get("/api/v1/expiry/risk", ownerA.accessToken()).body().path("batches").size()).isZero();
        assertThat(api.get("/api/v1/expiry/batches", ownerA.accessToken()).body().path("groups").size()).isZero();
        assertThat(api.post("/api/v1/expiry/actions", ownerA.accessToken(), Map.of("batchId", batchB,
                "action", "MOVE_FRONT")).code()).isEqualTo("NOT_FOUND");
        assertThat(api.get("/api/v1/expiry/risk", ownerB.accessToken()).body().path("batches").size()).isEqualTo(1);
        long expenseCategoryB = api.post("/api/v1/expense-categories", ownerB.accessToken(), Map.of("name", "Охрана"))
                .body().path("id").asLong();
        var expense = api.post("/api/v1/expenses", ownerB.accessToken(), Map.of("expenseDate",
                java.time.LocalDate.now(clock.withZone(java.time.ZoneId.of("Asia/Bishkek"))).toString(),
                "categoryId", expenseCategoryB, "amount", "500.00", "paymentMethod", "CASH"));
        assertThat(expense.status()).as(expense.raw()).isEqualTo(201);
        long expenseB = expense.body().path("id").asLong();
        var orderB = api.post("/api/v1/purchase-orders", ownerB.accessToken(), Map.of("supplierId", supplierB,
                "lines", List.of(Map.of("productId", productB.path("id").asLong(), "quantity", "5"))));
        assertThat(orderB.status()).as(orderB.raw()).isEqualTo(201);
        long purchaseOrderB = orderB.body().path("id").asLong();
        var recurring = api.post("/api/v1/recurring-expenses", ownerB.accessToken(), Map.of("categoryId",
                expenseCategoryB, "amount", "700.00", "paymentMethod", "CASH", "dayOfMonth", 28));
        assertThat(recurring.status()).as(recurring.raw()).isEqualTo(201);
        long recurringB = recurring.body().path("id").asLong();
        // Журнал и шаблоны расходов: чужие записи не видны (FR-212)
        assertThat(api.get("/api/v1/audit-log", ownerA.accessToken()).body().path("items").findValuesAsString("eventType"))
                .doesNotContain("PURCHASE_POSTED", "RECURRING_EXPENSE_CHANGED");
        assertThat(api.get("/api/v1/recurring-expenses", ownerA.accessToken()).body().size()).isZero();
        // Пополнение: чужие товары и заказы не видны
        assertThat(api.get("/api/v1/purchase-orders", ownerA.accessToken()).body().path("items").size()).isZero();
        assertThat(api.get("/api/v1/replenishment/recommendations", ownerA.accessToken()).body().path("groups").size())
                .isZero();
        assertThat(api.post("/api/v1/purchase-orders", ownerA.accessToken(), Map.of("supplierId", supplierB,
                "lines", List.of())).code()).isEqualTo("NOT_FOUND");
        // Чей id подставлять: префикс шаблона → объект магазина B. У экспорта отчёта объекта нет:
        // неизвестное имя отчёта — тоже 404, а данные берутся только из магазина текущего пользователя.
        Map<String, Long> ids = Map.ofEntries(
                Map.entry("/api/v1/expenses/{id}", expenseB),
                Map.entry("/api/v1/expense-categories/{id}", expenseCategoryB),
                Map.entry("/api/v1/reports/{name}", 0L),
                Map.entry("/api/v1/sales/{id}", sale.body().path("id").asLong()),
                Map.entry("/api/v1/returns/{id}", returnB.body().path("id").asLong()),
                Map.entry("/api/v1/write-offs/{id}", writeOffB),
                Map.entry("/api/v1/stock-counts/{id}", countB),
                Map.entry("/api/v1/users/{id}", staffB.userId()),
                Map.entry("/api/v1/products/{id}", productB.path("id").asLong()),
                Map.entry("/api/v1/categories/{id}", categoryB),
                Map.entry("/api/v1/suppliers/{id}", supplierB),
                Map.entry("/api/v1/purchases/{id}/cancel", postedB),
                Map.entry("/api/v1/purchases/{id}/payment-status", postedB),
                Map.entry("/api/v1/recurring-expenses/{id}", recurringB),
                Map.entry("/api/v1/purchases/{id}", draftB),
                Map.entry("/api/v1/batches/{id}", batchB),
                Map.entry("/api/v1/purchase-orders/{id}", purchaseOrderB),
                Map.entry("/api/v1/replenishment/recommendations/{productId}", 0L));


        List<String> routesWithId = RoleMatrixIT.applicationRoutes(mapping).stream()
                .filter(route -> route.contains("{"))
                .toList();
        List<String> failures = new ArrayList<>();
        for (String route : new TreeSet<>(routesWithId)) {
            String method = route.substring(0, route.indexOf(' '));
            String pattern = route.substring(route.indexOf(' ') + 1);
            // Самый длинный подходящий префикс: у отмены — проведённая приёмка, у остальных — черновик
            var owner = ids.keySet().stream().filter(pattern::startsWith)
                    .max(java.util.Comparator.comparingInt(String::length));
            if (owner.isEmpty()) {
                failures.add(route + ": не описано, id какого объекта магазина B подставлять");
                continue;
            }
            String path = pattern.replace("{id}", Long.toString(ids.get(owner.get())))
                    .replace("{barcodeId}", Long.toString(barcodeB))
                    .replace("{name}", "unknown-report")
                    .replace("{productId}", Long.toString(productB.path("id").asLong()));
            Object body = BODIES.getOrDefault(route, method.equals("GET") ? null : "{}");
            var response = api.send(method, path, ownerA.accessToken(), body,
                    Map.of("Idempotency-Key", java.util.UUID.randomUUID().toString()));
            if (response.status() != 404 || !"NOT_FOUND".equals(response.code())) {
                failures.add(route + ": expected 404 NOT_FOUND, got " + response.status() + " " + response.code());
            }
        }

        assertThat(failures).isEmpty();
        assertThat(routesWithId).isNotEmpty();
        // Данные магазина B не изменились
        assertThat(jdbc.queryForObject("select full_name from app_user where id = ?", String.class, staffB.userId()))
                .isEqualTo(nameBefore);
        assertThat(jdbc.queryForObject("select active from app_user where id = ?", Boolean.class, staffB.userId())).isTrue();
        assertThat(jdbc.queryForObject("select count(*) from user_permission where user_id = ?", Long.class,
                staffB.userId())).isZero();
        assertThat(api.get("/api/v1/auth/me", staffB.accessToken()).status()).isEqualTo(200);
        var productAfter = api.get("/api/v1/products/" + productB.path("id").asLong(), ownerB.accessToken()).body();
        assertThat(productAfter.path("name").asString()).isEqualTo("Сок");
        assertThat(productAfter.path("active").asBoolean()).isTrue();
        assertThat(productAfter.path("barcodes").size()).isEqualTo(1);
        assertThat(jdbc.queryForObject("select active from category where id = ?", Boolean.class, categoryB)).isTrue();
        assertThat(jdbc.queryForObject("select active from supplier where id = ?", Boolean.class, supplierB)).isTrue();
        assertThat(jdbc.queryForObject("select status from purchase where id = ?", String.class, draftB)).isEqualTo("DRAFT");
        assertThat(jdbc.queryForObject("select status from purchase where id = ?", String.class, postedB)).isEqualTo("POSTED");
        assertThat(jdbc.queryForObject("select payment_status from purchase where id = ?", String.class, postedB))
                .isEqualTo("UNPAID");
        assertThat(jdbc.queryForObject("select active from recurring_expense where id = ?", Boolean.class, recurringB))
                .isTrue();
        // 3 принято − 1 списано − 1 продано + 1 возвращено магазином B
        assertThat(jdbc.queryForObject("select qty_on_hand from batch where id = ?", java.math.BigDecimal.class, batchB))
                .isEqualByComparingTo("2");
        assertThat(jdbc.queryForObject("select status from batch where id = ?", String.class, batchB)).isEqualTo("ACTIVE");
        assertThat(jdbc.queryForObject("select markdown_price from batch where id = ?", java.math.BigDecimal.class, batchB))
                .isNull();
        assertThat(jdbc.queryForObject("select pos_favorite from product where id = ?", Boolean.class,
                productB.path("id").asLong())).isFalse();
        assertThat(jdbc.queryForObject("select status from write_off where id = ?", String.class, writeOffB))
                .isEqualTo("POSTED");
        assertThat(jdbc.queryForObject("select status from stock_count where id = ?", String.class, countB))
                .isEqualTo("DRAFT");
        assertThat(jdbc.queryForObject("select status from purchase_order where id = ?", String.class, purchaseOrderB))
                .isEqualTo("DRAFT");
        assertThat(jdbc.queryForObject("select safety_days from product where id = ?", Integer.class,
                productB.path("id").asLong())).isNull();
        assertThat(jdbc.queryForObject("select deleted_at is null from expense where id = ?", Boolean.class, expenseB))
                .isTrue();
        assertThat(jdbc.queryForObject("select amount from expense where id = ?", java.math.BigDecimal.class, expenseB))
                .isEqualByComparingTo("500.00");
        assertThat(jdbc.queryForObject("select active from expense_category where id = ?", Boolean.class,
                expenseCategoryB)).isTrue();
    }

    @Test
    void storeIdInBodyCannotSwitchStore() {
        var ownerA = api.registerStore(ApiClient.uniqueLogin("mass.a"));
        var ownerB = api.registerStore(ApiClient.uniqueLogin("mass.b"));
        var response = api.post("/api/v1/users", ownerA.accessToken(), Map.of("fullName", "X",
                "login", ApiClient.uniqueLogin("x"), "temporaryPassword", "Vremennyi-77", "storeId", ownerB.storeId()));
        assertThat(response.status()).isEqualTo(400);
        assertThat(api.get("/api/v1/users", ownerB.accessToken()).body().path("items").size()).isEqualTo(1);
    }

}
