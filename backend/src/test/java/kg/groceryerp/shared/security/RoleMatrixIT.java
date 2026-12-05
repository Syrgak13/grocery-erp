package kg.groceryerp.shared.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import kg.groceryerp.support.ApiClient;
import kg.groceryerp.support.ApiIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * AC-AUTH-03, NFR-032, ROLE_PERMISSIONS §5: матрица прав хранится здесь как данные (API.md §5).
 * Тест берёт ВСЕ маршруты приложения из Spring и падает, если маршрут не описан в матрице, —
 * новый маршрут нельзя добавить, не решив, кому он доступен. Для каждого маршрута проверяются:
 * аноним, OWNER, STAFF без прав и STAFF с каждым делегированным правом.
 */
class RoleMatrixIT extends ApiIntegrationTest {

    /** Кому доступен маршрут: публично, любому вошедшему, только OWNER или OWNER + STAFF с правом. */
    sealed interface Rule {
        record Public() implements Rule { }
        record Authenticated() implements Rule { }
        record Owner() implements Rule { }
        record WithPermission(Permission permission) implements Rule { }
    }

    static final Rule PUBLIC = new Rule.Public();
    static final Rule ANY = new Rule.Authenticated();
    static final Rule OWNER = new Rule.Owner();
    static final Rule RECEIVE = new Rule.WithPermission(Permission.PURCHASE_RECEIVE);
    static final Rule WRITEOFF = new Rule.WithPermission(Permission.STOCK_WRITEOFF);
    static final Rule COUNT = new Rule.WithPermission(Permission.STOCK_COUNT);

    /** API.md §5.1–5.6. */
    static final Map<String, Rule> MATRIX = Map.ofEntries(
            Map.entry("POST /api/v1/auth/login", PUBLIC),
            Map.entry("POST /api/v1/auth/refresh", PUBLIC),
            Map.entry("POST /api/v1/stores/register", PUBLIC),
            Map.entry("POST /api/v1/auth/logout", ANY),
            Map.entry("POST /api/v1/auth/logout-all", ANY),
            Map.entry("GET /api/v1/auth/me", ANY),
            Map.entry("POST /api/v1/auth/change-password", ANY),
            Map.entry("GET /api/v1/store", ANY),
            Map.entry("PUT /api/v1/store", OWNER),
            Map.entry("GET /api/v1/users", OWNER),
            Map.entry("POST /api/v1/users", OWNER),
            Map.entry("GET /api/v1/users/{id}", OWNER),
            Map.entry("PUT /api/v1/users/{id}", OWNER),
            Map.entry("POST /api/v1/users/{id}/deactivate", OWNER),
            Map.entry("POST /api/v1/users/{id}/activate", OWNER),
            Map.entry("POST /api/v1/users/{id}/reset-password", OWNER),
            Map.entry("PUT /api/v1/users/{id}/permissions", OWNER),
            Map.entry("GET /api/v1/categories", ANY),
            Map.entry("POST /api/v1/categories", OWNER),
            Map.entry("PUT /api/v1/categories/{id}", OWNER),
            Map.entry("POST /api/v1/categories/{id}/archive", OWNER),
            Map.entry("GET /api/v1/products", ANY),
            Map.entry("GET /api/v1/products/lookup", ANY),
            Map.entry("GET /api/v1/products/{id}", ANY),
            Map.entry("POST /api/v1/products", OWNER),
            Map.entry("PUT /api/v1/products/{id}", OWNER),
            Map.entry("POST /api/v1/products/{id}/archive", OWNER),
            Map.entry("POST /api/v1/products/{id}/restore", OWNER),
            Map.entry("GET /api/v1/products/{id}/price-history", OWNER),
            Map.entry("POST /api/v1/products/{id}/barcodes", OWNER),
            Map.entry("POST /api/v1/products/{id}/barcodes/generate", OWNER),
            Map.entry("DELETE /api/v1/products/{id}/barcodes/{barcodeId}", OWNER),
            Map.entry("GET /api/v1/suppliers", ANY),
            Map.entry("GET /api/v1/suppliers/{id}", OWNER),
            Map.entry("POST /api/v1/suppliers", OWNER),
            Map.entry("PUT /api/v1/suppliers/{id}", OWNER),
            Map.entry("POST /api/v1/suppliers/{id}/archive", OWNER),
            Map.entry("POST /api/v1/suppliers/{id}/restore", OWNER),
            Map.entry("GET /api/v1/products/{id}/batches", ANY),
            Map.entry("GET /api/v1/batches/{id}", ANY),
            Map.entry("GET /api/v1/movements", ANY),
            Map.entry("GET /api/v1/purchases", RECEIVE),
            Map.entry("POST /api/v1/purchases", RECEIVE),
            Map.entry("GET /api/v1/purchases/{id}", RECEIVE),
            Map.entry("PUT /api/v1/purchases/{id}", RECEIVE),
            Map.entry("DELETE /api/v1/purchases/{id}", RECEIVE),
            Map.entry("POST /api/v1/purchases/{id}/post", RECEIVE),
            Map.entry("POST /api/v1/purchases/{id}/cancel", OWNER),
            // Sprint 4: списания, инвентаризация, блокировка, сверка, импорт
            Map.entry("GET /api/v1/write-offs", WRITEOFF),
            Map.entry("POST /api/v1/write-offs", WRITEOFF),
            Map.entry("GET /api/v1/write-offs/{id}", WRITEOFF),
            Map.entry("POST /api/v1/write-offs/bulk-expired/preview", OWNER),
            Map.entry("POST /api/v1/write-offs/bulk-expired", OWNER),
            Map.entry("POST /api/v1/write-offs/{id}/reverse", OWNER),
            Map.entry("GET /api/v1/stock-counts", COUNT),
            Map.entry("POST /api/v1/stock-counts", COUNT),
            Map.entry("GET /api/v1/stock-counts/{id}", COUNT),
            Map.entry("PUT /api/v1/stock-counts/{id}/lines", COUNT),
            Map.entry("POST /api/v1/stock-counts/{id}/post", COUNT),
            Map.entry("DELETE /api/v1/stock-counts/{id}", COUNT),
            Map.entry("POST /api/v1/stock-adjustments", COUNT),
            Map.entry("POST /api/v1/batches/{id}/block", OWNER),
            Map.entry("POST /api/v1/batches/{id}/unblock", OWNER),
            Map.entry("GET /api/v1/stock/value", OWNER),
            Map.entry("POST /api/v1/stock/reconciliation", OWNER),
            Map.entry("GET /api/v1/stock/reconciliation/latest", OWNER),
            Map.entry("POST /api/v1/products/import", OWNER),
            Map.entry("GET /api/v1/products/import/template", OWNER),
            // Sprint 5: касса, уценка, избранное
            Map.entry("POST /api/v1/sales/quote", ANY),
            Map.entry("POST /api/v1/sales", ANY),
            Map.entry("GET /api/v1/sales", ANY),
            Map.entry("GET /api/v1/sales/my-summary", ANY),
            Map.entry("GET /api/v1/sales/{id}", ANY),
            // Sprint 7: возвраты (STAFF — по чекам текущего дня, проверка в сервисе, AC-RET-06)
            Map.entry("GET /api/v1/sales/{id}/returnable", ANY),
            Map.entry("GET /api/v1/sales/returnable", ANY),
            Map.entry("POST /api/v1/returns", ANY),
            Map.entry("GET /api/v1/returns", ANY),
            Map.entry("GET /api/v1/returns/{id}", ANY),
            // Sprint 8: сроки и центр действий (STAFF — без денег; права на отдельные действия — в сервисе)
            Map.entry("GET /api/v1/purchase-orders", OWNER),
            Map.entry("POST /api/v1/purchase-orders", OWNER),
            Map.entry("GET /api/v1/purchase-orders/expected", RECEIVE),
            Map.entry("GET /api/v1/purchase-orders/{id}", OWNER),
            Map.entry("PUT /api/v1/purchase-orders/{id}", OWNER),
            Map.entry("POST /api/v1/purchase-orders/{id}/order", OWNER),
            Map.entry("POST /api/v1/purchase-orders/{id}/reschedule", OWNER),
            Map.entry("POST /api/v1/purchase-orders/{id}/cancel", OWNER),
            Map.entry("GET /api/v1/purchase-orders/{id}/receipt-lines", RECEIVE),
            Map.entry("GET /api/v1/replenishment/recommendations", OWNER),
            Map.entry("GET /api/v1/replenishment/recommendations/{productId}", OWNER),
            Map.entry("GET /api/v1/replenishment/summary", OWNER),
            Map.entry("POST /api/v1/replenishment/orders", OWNER),
            Map.entry("GET /api/v1/products/{id}/replenishment", OWNER),
            Map.entry("PUT /api/v1/products/{id}/replenishment", OWNER),
            Map.entry("GET /api/v1/expiry/batches", ANY),
            Map.entry("GET /api/v1/expiry/risk", ANY),
            Map.entry("GET /api/v1/expiry/risk/summary", OWNER),
            Map.entry("GET /api/v1/expiry/actions", ANY),
            Map.entry("POST /api/v1/expiry/actions", ANY),
            Map.entry("GET /api/v1/expiry/saved", OWNER),
            Map.entry("POST /api/v1/expiry/recalculate", OWNER),
            Map.entry("PUT /api/v1/batches/{id}/markdown", OWNER),
            Map.entry("DELETE /api/v1/batches/{id}/markdown", OWNER),
            Map.entry("GET /api/v1/products/favorites", ANY),
            Map.entry("PUT /api/v1/products/{id}/favorite", OWNER),
            // Sprint 6: расходы, отчёты, панель владельца (AC-EXPN-04, AC-REP-04)
            Map.entry("GET /api/v1/expenses", OWNER),
            Map.entry("POST /api/v1/expenses", OWNER),
            Map.entry("PUT /api/v1/expenses/{id}", OWNER),
            Map.entry("DELETE /api/v1/expenses/{id}", OWNER),
            Map.entry("GET /api/v1/expense-categories", OWNER),
            Map.entry("POST /api/v1/expense-categories", OWNER),
            Map.entry("PUT /api/v1/expense-categories/{id}", OWNER),
            Map.entry("DELETE /api/v1/expense-categories/{id}", OWNER),
            Map.entry("GET /api/v1/reports/sales", OWNER),
            Map.entry("GET /api/v1/reports/gross-profit", OWNER),
            Map.entry("GET /api/v1/reports/pnl", OWNER),
            Map.entry("GET /api/v1/reports/margin", OWNER),
            Map.entry("GET /api/v1/reports/discounts", OWNER),
            Map.entry("GET /api/v1/reports/write-offs", OWNER),
            Map.entry("GET /api/v1/reports/{name}/export", OWNER),
            Map.entry("GET /api/v1/dashboard/owner", OWNER),
            // Sprint 10: панель STAFF, журнал, оплата приёмок, история поставщика, регулярные расходы
            Map.entry("GET /api/v1/dashboard/staff", ANY),
            Map.entry("GET /api/v1/audit-log", OWNER),
            Map.entry("PATCH /api/v1/purchases/{id}/payment-status", OWNER),
            Map.entry("GET /api/v1/suppliers/{id}/purchases", OWNER),
            Map.entry("GET /api/v1/recurring-expenses", OWNER),
            Map.entry("POST /api/v1/recurring-expenses", OWNER),
            Map.entry("PUT /api/v1/recurring-expenses/{id}", OWNER),
            Map.entry("DELETE /api/v1/recurring-expenses/{id}", OWNER));

    /** Поля тела 403: только описание ошибки, никаких бизнес-данных (FR-004). */
    static final Set<String> PROBLEM_FIELDS = Set.of("type", "title", "status", "code", "message", "requestId", "timestamp");

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    RequestMappingHandlerMapping mapping;

    static Set<String> applicationRoutes(RequestMappingHandlerMapping mapping) {
        Set<String> routes = new TreeSet<>();
        mapping.getHandlerMethods().forEach((info, method) -> {
            if (!method.getBeanType().getPackageName().startsWith("kg.groceryerp.")) {
                return;
            }
            info.getMethodsCondition().getMethods().forEach(httpMethod ->
                    info.getPatternValues().forEach(pattern -> routes.add(httpMethod.name() + " " + pattern)));
        });
        return routes;
    }

    @Test
    void everyRouteIsDescribedInMatrix() {
        assertThat(applicationRoutes(mapping)).isEqualTo(new TreeSet<>(MATRIX.keySet()));
    }

    @Test
    void AC_AUTH_03_everyRouteAnswersAccordingToMatrix() {
        String ownerLogin = ApiClient.uniqueLogin("matrix");
        var owner = api.registerStore(ownerLogin);
        String staffLogin = ApiClient.uniqueLogin("matrix.staff");
        var staff = api.createActiveStaff(owner, staffLogin);
        List<String> failures = new ArrayList<>();

        for (var entry : new TreeSet<>(MATRIX.keySet())) {
            Rule rule = MATRIX.get(entry);
            String method = entry.substring(0, entry.indexOf(' '));
            String path = entry.substring(entry.indexOf(' ') + 1).replaceAll("\\{[A-Za-z]+}", "999999999");

            // Аноним
            var anonymous = api.send(method, path, null, body(method), Map.of());
            if (rule instanceof Rule.Public) {
                expectNot(failures, entry, "anonymous", anonymous, "UNAUTHENTICATED", "ACCESS_DENIED");
            } else {
                expect(failures, entry, "anonymous", anonymous, 401, "UNAUTHENTICATED");
            }
            if (rule instanceof Rule.Public) {
                continue;
            }
            // OWNER: разрешено всё. Новый вход на каждый вызов — logout-all завершает сеансы.
            var asOwner = api.send(method, path, api.loginOk(ownerLogin, ApiClient.STRONG_PASSWORD).accessToken(),
                    body(method), Map.of());
            expectNot(failures, entry, "OWNER", asOwner, "UNAUTHENTICATED", "ACCESS_DENIED");

            // STAFF без прав и с каждым правом по отдельности
            List<Set<Permission>> staffVariants = new ArrayList<>();
            staffVariants.add(Set.of());
            for (Permission permission : Permission.values()) {
                staffVariants.add(Set.of(permission));
            }
            for (Set<Permission> permissions : staffVariants) {
                setPermissions(owner, staff.userId(), permissions);
                var asStaff = api.send(method, path, api.loginOk(staffLogin, ApiClient.STRONG_PASSWORD).accessToken(),
                        body(method), Map.of());
                String actor = "STAFF" + permissions;
                boolean allowed = switch (rule) {
                    case Rule.Authenticated a -> true;
                    case Rule.Owner o -> false;
                    case Rule.WithPermission p -> permissions.contains(p.permission());
                    case Rule.Public p -> true;
                };
                if (allowed) {
                    expectNot(failures, entry, actor, asStaff, "UNAUTHENTICATED", "ACCESS_DENIED");
                } else {
                    expect(failures, entry, actor, asStaff, 403, "ACCESS_DENIED");
                    Set<String> fields = new TreeSet<>(asStaff.body().propertyNames());
                    if (!PROBLEM_FIELDS.containsAll(fields)) {
                        failures.add(entry + " as " + actor + ": 403 body has extra fields " + fields);
                    }
                }
            }
            setPermissions(owner, staff.userId(), Set.of());
        }
        assertThat(failures).as("Нарушения матрицы прав").isEmpty();
    }

    private void setPermissions(ApiClient.Session owner, long staffId, Set<Permission> permissions) {
        var token = api.loginOk(owner.me().path("login").asString(), ApiClient.STRONG_PASSWORD).accessToken();
        var codes = permissions.isEmpty() ? List.<String>of()
                : EnumSet.copyOf(permissions).stream().map(Permission::code).toList();
        var response = api.put("/api/v1/users/" + staffId + "/permissions", token, Map.of("permissions", codes));
        assertThat(response.status()).isEqualTo(200);
    }

    private static Object body(String method) {
        return method.equals("GET") ? null : "{}";
    }

    private static void expect(List<String> failures, String route, String actor, ApiClient.Response response,
                               int status, String code) {
        if (response.status() != status || !code.equals(response.code())) {
            failures.add(route + " as " + actor + ": expected " + status + " " + code + ", got "
                    + response.status() + " " + response.code());
        }
    }

    private static void expectNot(List<String> failures, String route, String actor, ApiClient.Response response,
                                  String... forbiddenCodes) {
        for (String code : forbiddenCodes) {
            if (code.equals(response.code())) {
                failures.add(route + " as " + actor + ": unexpected " + response.status() + " " + code);
            }
        }
    }
}
