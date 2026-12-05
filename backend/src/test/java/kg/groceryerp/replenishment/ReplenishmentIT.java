package kg.groceryerp.replenishment;

import static org.assertj.core.api.Assertions.assertThat;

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
 * Пополнение и заказы поставщику (Sprint 9): AC-REPL-07, 10, AC-PUR-08, 09, 12, AC-SUP-03, AC-CAT-10 и гонка двух
 * приёмок по одному заказу.
 */
class ReplenishmentIT extends ApiIntegrationTest {

    @Autowired
    JdbcTemplate jdbc;

    private LocalDate today() {
        return LocalDate.ofInstant(clock.instant(), ZoneId.of("Asia/Bishkek"));
    }

    private static Map<String, String> key() {
        return Map.of("Idempotency-Key", UUID.randomUUID().toString());
    }

    private long product(String token, String name) {
        var response = api.post("/api/v1/products", token, Map.of("name", name, "unit", "PCS", "retailPrice", "50.00",
                "trackExpiry", true));
        assertThat(response.status()).as(response.raw()).isEqualTo(201);
        return response.body().path("id").asLong();
    }

    private long supplier(String token, String name, int leadTimeDays) {
        var response = api.post("/api/v1/suppliers", token, Map.of("name", name, "leadTimeDays", leadTimeDays));
        assertThat(response.status()).as(response.raw()).isEqualTo(201);
        return response.body().path("supplier").path("id").asLong();
    }

    private long draftPurchase(String token, Long supplierId, Long orderId, long productId, String qty) {
        Map<String, Object> line = Map.of("productId", productId, "quantity", qty, "unitCost", "30.0000",
                "expiryDate", today().plusDays(30).toString());
        Map<String, Object> body = new HashMap<>(Map.of("lines", List.of(line)));
        if (supplierId != null) {
            body.put("supplierId", supplierId);
        }
        if (orderId != null) {
            body.put("purchaseOrderId", orderId);
        }
        var response = api.post("/api/v1/purchases", token, body);
        assertThat(response.status()).as(response.raw()).isEqualTo(201);
        return response.body().path("id").asLong();
    }

    private ApiClient.Response post(String token, long purchaseId) {
        return api.send("POST", "/api/v1/purchases/" + purchaseId + "/post", token,
                Map.of("confirmSuspiciousExpiry", true), key());
    }

    private void receive(String token, Long supplierId, long productId, String qty) {
        var posted = post(token, draftPurchase(token, supplierId, null, productId, qty));
        assertThat(posted.status()).as(posted.raw()).isEqualTo(200);
    }

    /** {@code qty} проданных единиц три дня назад при первой приёмке 60 дней назад: D = qty / 28. */
    private void history(ApiClient.Session owner, long productId, int qty) {
        jdbc.update("UPDATE product_stock SET first_receipt_date = ? WHERE store_id = ? AND product_id = ?",
                java.sql.Date.valueOf(today().minusDays(60)), owner.storeId(), productId);
        LocalDate day = today().minusDays(3);
        Long saleId = jdbc.queryForObject("""
                INSERT INTO sale (store_id, number, cashier_id, payment_method, gross_amount, discount_amount,
                                  total_amount, cost_amount, business_date, posted_at)
                VALUES (?, 900000 + ?, ?, 'CARD', 0, 0, 0, 0, ?, now()) RETURNING id""", Long.class,
                owner.storeId(), productId % 1000, owner.userId(), java.sql.Date.valueOf(day));
        jdbc.update("""
                INSERT INTO sale_item (store_id, sale_id, line_no, product_id, product_name, unit, quantity, base_price,
                                       gross_amount, line_discount_amount, receipt_discount_amount, markdown_amount,
                                       total_amount, unit_cost, cost_amount, business_date)
                VALUES (?, ?, 1, ?, 'История', 'PCS', ?, 1, ?, 0, 0, 0, ?, 0, 0, ?)""",
                owner.storeId(), saleId, productId, qty, qty, qty, java.sql.Date.valueOf(day));
    }

    private static JsonNode item(JsonNode recommendations, long productId) {
        for (JsonNode group : recommendations.path("groups")) {
            for (JsonNode item : group.path("items")) {
                if (item.path("product").path("id").asLong() == productId) {
                    return item;
                }
            }
        }
        throw new AssertionError("product " + productId + " not found in " + recommendations);
    }

    private JsonNode order(String token, long id) {
        var response = api.get("/api/v1/purchase-orders/" + id, token);
        assertThat(response.status()).as(response.raw()).isEqualTo(200);
        return response.body();
    }

    @Test
    void AC_REPL_07_10_AC_PUR_12_groupsOrderWithChangedQuantityAndPreferredSupplier() {
        var owner = api.registerStore(ApiClient.uniqueLogin("repl07"));
        String token = owner.accessToken();
        long supplier = supplier(token, "Молочный двор", 2);
        long milk = product(token, "Молоко");
        long bread = product(token, "Хлеб");
        receive(token, supplier, milk, "1");
        receive(token, null, bread, "1");
        history(owner, milk, 140); // D = 5
        history(owner, bread, 56);  // D = 2

        JsonNode recs = api.get("/api/v1/replenishment/recommendations", token).body();
        JsonNode groups = recs.path("groups");
        assertThat(groups.size()).isEqualTo(2);
        assertThat(groups.get(0).path("supplier").path("id").asLong()).isEqualTo(supplier);
        assertThat(groups.get(1).path("supplier").isNull()).as("«Без поставщика» последней").isTrue();
        JsonNode milkItem = item(recs, milk);
        assertThat(milkItem.path("supplierSource").asString()).isEqualTo("LAST_PURCHASE");
        assertThat(milkItem.path("recommended").asBoolean()).isTrue();
        assertThat(milkItem.path("explanation").path("code").asString()).isEqualTo("REPLENISHMENT_EXPLANATION");
        assertThat(milkItem.path("explanation").path("params").path("L").asInt()).isEqualTo(2);
        String recommended = milkItem.path("quantity").asString();
        assertThat(item(recs, bread).path("supplierSource").asString()).isEqualTo("NONE");

        // Фильтр «Без поставщика» (supplierId = 0)
        JsonNode none = api.get("/api/v1/replenishment/recommendations?supplierId=0", token).body();
        assertThat(none.path("groups").size()).isEqualTo(1);
        assertThat(none.path("groups").get(0).path("items").get(0).path("product").path("id").asLong()).isEqualTo(bread);

        // AC-PUR-12: количество изменено, рекомендация и объяснение сохранены в строке
        var created = api.post("/api/v1/replenishment/orders", token, Map.of("supplierId", supplier,
                "lines", List.of(Map.of("productId", milk, "quantity", "7"), Map.of("productId", bread, "quantity", "3"))));
        assertThat(created.status()).as(created.raw()).isEqualTo(201);
        JsonNode order = order(token, created.body().path("orderId").asLong());
        assertThat(order.path("status").asString()).isEqualTo("DRAFT");
        JsonNode milkLine = order.path("lines").get(0);
        assertThat(milkLine.path("productId").asLong()).isEqualTo(milk);
        assertThat(milkLine.path("orderedQty").asString()).isEqualTo("7.000");
        assertThat(milkLine.path("recommendedQty").asString()).isEqualTo(recommended);
        assertThat(milkLine.path("explanation").path("params").path("result").asString())
                .isEqualTo(milkItem.path("explanation").path("params").path("result").asString());

        // AC-REPL-10: поставщик, выбранный для товара без поставщика, запоминается как предпочтительный
        JsonNode settings = api.get("/api/v1/products/" + bread + "/replenishment", token).body();
        assertThat(settings.path("preferredSupplierId").asLong()).isEqualTo(supplier);
        assertThat(item(api.get("/api/v1/replenishment/recommendations", token).body(), bread)
                .path("supplierSource").asString()).isEqualTo("PREFERRED");

        // Только OWNER
        var staff = api.createActiveStaff(owner, ApiClient.uniqueLogin("repl07.s"));
        assertThat(api.get("/api/v1/replenishment/recommendations", staff.accessToken()).status()).isEqualTo(403);
        var summary = api.get("/api/v1/replenishment/summary", token).body();
        assertThat(summary.path("recommendations").asInt()).isEqualTo(2);
    }

    @Test
    void AC_PUR_08_09_partialReceiptOverdueAndCancel() {
        var owner = api.registerStore(ApiClient.uniqueLogin("pur08"));
        String token = owner.accessToken();
        long supplier = supplier(token, "Оптовик", 3);
        long sugar = product(token, "Сахар");
        long orderId = api.post("/api/v1/purchase-orders", token, Map.of("supplierId", supplier,
                "lines", List.of(Map.of("productId", sugar, "quantity", "100")))).body().path("id").asLong();
        assertThat(api.post("/api/v1/purchase-orders/" + orderId + "/order", token, Map.of()).code())
                .isEqualTo("VALIDATION_REQUIRED");
        var ordered = api.post("/api/v1/purchase-orders/" + orderId + "/order", token,
                Map.of("expectedDate", today().plusDays(2).toString()));
        assertThat(ordered.status()).as(ordered.raw()).isEqualTo(200);
        assertThat(ordered.body().path("status").asString()).isEqualTo("ORDERED");

        JsonNode template = api.get("/api/v1/purchase-orders/" + orderId + "/receipt-lines", token).body();
        assertThat(template.path("lines").get(0).path("quantity").asString()).isEqualTo("100.000");

        // Частичная приёмка 60 из 100 (FR-058)
        long purchase = draftPurchase(token, supplier, orderId, sugar, "60");
        assertThat(api.get("/api/v1/purchases/" + purchase, token).body().path("purchaseOrder").path("id").asLong())
                .isEqualTo(orderId);
        assertThat(post(token, purchase).status()).isEqualTo(200);
        JsonNode partial = order(token, orderId);
        assertThat(partial.path("status").asString()).isEqualTo("PARTIALLY_RECEIVED");
        assertThat(partial.path("lines").get(0).path("receivedQty").asString()).isEqualTo("60.000");
        assertThat(partial.path("lines").get(0).path("expectedQty").asString()).isEqualTo("40.000");
        assertThat(jdbc.queryForObject("select count(*) from purchase_item where purchase_order_item_id is not null"
                + " and purchase_id = ?", Integer.class, purchase)).isEqualTo(1);
        // AC-SUP-03: последняя цена пары обновлена проведением
        JsonNode link = api.get("/api/v1/products/" + sugar + "/replenishment", token).body().path("suppliers").get(0);
        assertThat(link.path("lastPurchasePrice").asString()).isEqualTo("30.0000");

        // AC-PUR-09: просрочено на 2 дня
        jdbc.update("UPDATE purchase_order SET expected_date = ? WHERE id = ?",
                java.sql.Date.valueOf(today().minusDays(2)), orderId);
        JsonNode expected = api.get("/api/v1/purchase-orders/expected", token).body().path("items").get(0);
        assertThat(expected.path("orderId").asLong()).isEqualTo(orderId);
        assertThat(expected.path("overdueDays").asInt()).isEqualTo(2);

        // Отмена приёмки возвращает ожидаемое
        var cancelled = api.send("POST", "/api/v1/purchases/" + purchase + "/cancel", token,
                null, key());
        assertThat(cancelled.status()).as(cancelled.raw()).isEqualTo(200);
        JsonNode back = order(token, orderId);
        assertThat(back.path("status").asString()).isEqualTo("ORDERED");
        assertThat(back.path("lines").get(0).path("expectedQty").asString()).isEqualTo("100.000");

        // BR-153: отмена остатка
        var cancel = api.post("/api/v1/purchase-orders/" + orderId + "/cancel", token, Map.of());
        assertThat(cancel.status()).as(cancel.raw()).isEqualTo(200);
        assertThat(cancel.body().path("status").asString()).isEqualTo("CANCELLED");
        assertThat(cancel.body().path("lines").get(0).path("cancelledQty").asString()).isEqualTo("100.000");
        assertThat(api.get("/api/v1/purchase-orders/" + orderId + "/receipt-lines", token).code())
                .isEqualTo("PURCHASE_ORDER_NOT_OPEN");
        assertThat(api.get("/api/v1/purchase-orders/expected", token).body().path("items").size()).isZero();
    }

    @Test
    void AC_SUP_03_AC_CAT_10_productParametersAndPairLeadTime() {
        var owner = api.registerStore(ApiClient.uniqueLogin("sup03"));
        String token = owner.accessToken();
        long supplier = supplier(token, "Фрукты", 3);
        long apples = product(token, "Яблоки");
        receive(token, supplier, apples, "1");
        history(owner, apples, 280); // D = 10

        var saved = api.put("/api/v1/products/" + apples + "/replenishment", token, Map.of("preferredSupplierId",
                supplier, "safetyDays", 2, "orderMultiple", "12", "minOrderQty", "24",
                "suppliers", List.of(Map.of("supplierId", supplier, "leadTimeDays", 1))));
        assertThat(saved.status()).as(saved.raw()).isEqualTo(200);
        JsonNode settings = api.get("/api/v1/products/" + apples + "/replenishment", token).body();
        assertThat(settings.path("safetyDays").asInt()).isEqualTo(2);
        assertThat(settings.path("orderMultiple").asString()).isEqualTo("12.000");
        assertThat(settings.path("minOrderQty").asString()).isEqualTo("24.000");
        JsonNode link = settings.path("suppliers").get(0);
        assertThat(link.path("leadTimeDays").asInt()).isEqualTo(1);
        assertThat(link.path("supplierLeadTimeDays").asInt()).isEqualTo(3);

        JsonNode params = item(api.get("/api/v1/replenishment/recommendations", token).body(), apples)
                .path("explanation").path("params");
        assertThat(params.path("L").asInt()).as("срок пары важнее срока поставщика").isEqualTo(1);
        assertThat(params.path("safetyDays").asInt()).isEqualTo(2);
        assertThat(params.path("multiple").asString()).isEqualTo("12.000");
        assertThat(new java.math.BigDecimal(params.path("result").asString()).remainder(java.math.BigDecimal.valueOf(12)))
                .isEqualByComparingTo("0");

        var invalid = api.put("/api/v1/products/" + apples + "/replenishment", token, Map.of("safetyDays", 31));
        assertThat(invalid.status()).isEqualTo(400);
        var staff = api.createActiveStaff(owner, ApiClient.uniqueLogin("sup03.s"));
        assertThat(api.get("/api/v1/products/" + apples + "/replenishment", staff.accessToken()).status())
                .isEqualTo(403);
    }

    @Test
    void staffWithReceivePermissionSeesExpectedWithoutPrices() {
        var owner = api.registerStore(ApiClient.uniqueLogin("pur.staff"));
        String token = owner.accessToken();
        long supplier = supplier(token, "Хлебозавод", 1);
        long bread = product(token, "Батон");
        receive(token, supplier, bread, "1");
        long orderId = api.post("/api/v1/purchase-orders", token, Map.of("supplierId", supplier,
                "expectedDate", today().toString(),
                "lines", List.of(Map.of("productId", bread, "quantity", "10")))).body().path("id").asLong();
        api.post("/api/v1/purchase-orders/" + orderId + "/order", token, Map.of("expectedDate", today().toString()));

        var staff = api.createActiveStaff(owner, ApiClient.uniqueLogin("pur.staff.s"));
        var granted = api.put("/api/v1/users/" + staff.userId() + "/permissions", token,
                Map.of("permissions", List.of("purchase.receive")));
        assertThat(granted.status()).as(granted.raw()).isEqualTo(200);
        var expected = api.get("/api/v1/purchase-orders/expected", staff.accessToken());
        assertThat(expected.status()).as(expected.raw()).isEqualTo(200);
        assertThat(expected.body().path("items").size()).isEqualTo(1);
        var lines = api.get("/api/v1/purchase-orders/" + orderId + "/receipt-lines", staff.accessToken());
        assertThat(lines.status()).isEqualTo(200);
        assertThat(lines.body().path("lines").get(0).path("unitCost").isNull()).isTrue();
        assertThat(api.get("/api/v1/purchase-orders/" + orderId + "/receipt-lines", token).body()
                .path("lines").get(0).path("unitCost").asString()).isEqualTo("30.0000");
        assertThat(api.get("/api/v1/purchase-orders/" + orderId, staff.accessToken()).status()).isEqualTo(403);
        assertThat(api.get("/api/v1/replenishment/summary", token).body().path("expectedToday").asInt()).isEqualTo(1);
    }

    @Test
    void twoConcurrentReceiptsOfOneOrderAreBothCounted() throws Exception {
        var owner = api.registerStore(ApiClient.uniqueLogin("pur.race"));
        String token = owner.accessToken();
        long supplier = supplier(token, "Вода", 1);
        long water = product(token, "Вода");
        long orderId = api.post("/api/v1/purchase-orders", token, Map.of("supplierId", supplier,
                "lines", List.of(Map.of("productId", water, "quantity", "100")))).body().path("id").asLong();
        api.post("/api/v1/purchase-orders/" + orderId + "/order", token, Map.of("expectedDate", today().toString()));
        long first = draftPurchase(token, supplier, orderId, water, "60");
        long second = draftPurchase(token, supplier, orderId, water, "60");

        List<Long> ids = List.of(first, second);
        var counter = new java.util.concurrent.atomic.AtomicInteger();
        var responses = runTogether(2, () -> post(token, ids.get(counter.getAndIncrement())));
        assertThat(responses).allSatisfy(r -> assertThat(r.status()).as(r.raw()).isEqualTo(200));
        JsonNode order = order(token, orderId);
        // Приёмка сверх заказа допустима (D-063); ни одна из двух не потеряна
        assertThat(order.path("lines").get(0).path("receivedQty").asString()).isEqualTo("120.000");
        assertThat(order.path("lines").get(0).path("expectedQty").asString()).isEqualTo("0.000");
        assertThat(order.path("status").asString()).isEqualTo("RECEIVED");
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
