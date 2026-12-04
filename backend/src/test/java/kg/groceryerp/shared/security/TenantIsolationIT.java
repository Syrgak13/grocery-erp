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
    static final Map<String, Object> BODIES = Map.of(
            "PUT /api/v1/users/{id}", Map.of("fullName", "Взломщик"),
            "PUT /api/v1/users/{id}/permissions", Map.of("permissions", List.of("stock.writeoff")),
            "PUT /api/v1/products/{id}", Map.of("name", "Взлом", "unit", "PCS", "retailPrice", "1.00", "trackExpiry", true,
                    "version", 0),
            "PUT /api/v1/categories/{id}", Map.of("name", "Взлом", "version", 0),
            "POST /api/v1/products/{id}/barcodes", Map.of("barcode", "HACK-1"));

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
        // Чей id подставлять: префикс шаблона → объект магазина B
        Map<String, Long> ids = Map.of(
                "/api/v1/users/{id}", staffB.userId(),
                "/api/v1/products/{id}", productB.path("id").asLong(),
                "/api/v1/categories/{id}", categoryB);

        List<String> routesWithId = RoleMatrixIT.applicationRoutes(mapping).stream()
                .filter(route -> route.contains("{"))
                .toList();
        List<String> failures = new ArrayList<>();
        for (String route : new TreeSet<>(routesWithId)) {
            String method = route.substring(0, route.indexOf(' '));
            String pattern = route.substring(route.indexOf(' ') + 1);
            var owner = ids.keySet().stream().filter(pattern::startsWith).findFirst();
            if (owner.isEmpty()) {
                failures.add(route + ": не описано, id какого объекта магазина B подставлять");
                continue;
            }
            String path = pattern.replace("{id}", Long.toString(ids.get(owner.get())))
                    .replace("{barcodeId}", Long.toString(barcodeB));
            Object body = BODIES.getOrDefault(route, method.equals("GET") ? null : "{}");
            var response = api.send(method, path, ownerA.accessToken(), body, Map.of());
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
