package kg.groceryerp.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import kg.groceryerp.catalog.api.ProductCatalog;
import kg.groceryerp.support.ApiClient;
import kg.groceryerp.support.ApiIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/** Товары и штрихкоды: AC-CAT-01, 04–07, 09; AC-CATBC-01, 05, 06, 08, 09; FR-024, FR-025, FR-038. */
class ProductCatalogIT extends ApiIntegrationTest {

    @Autowired
    ProductCatalog catalog;

    @Autowired
    JdbcTemplate jdbc;

    private static Map<String, Object> product(String name, String price, Object... extra) {
        Map<String, Object> body = new HashMap<>();
        body.put("name", name);
        body.put("unit", "PCS");
        body.put("retailPrice", price);
        for (int i = 0; i < extra.length; i += 2) {
            body.put((String) extra[i], extra[i + 1]);
        }
        return body;
    }

    private JsonNode create(String token, Map<String, Object> body) {
        var response = api.post("/api/v1/products", token, body);
        assertThat(response.status()).as(response.raw()).isEqualTo(201);
        return response.body();
    }

    private static Map<String, Object> update(JsonNode product, Object... changes) {
        Map<String, Object> body = new HashMap<>();
        body.put("name", product.path("name").asString());
        body.put("unit", product.path("unit").asString());
        body.put("retailPrice", product.path("retailPrice").asString());
        body.put("trackExpiry", product.path("trackExpiry").asBoolean());
        body.put("version", product.path("version").asLong());
        if (!product.path("category").isNull() && !product.path("category").isMissingNode()) {
            body.put("categoryId", product.path("category").path("id").asLong());
        }
        for (int i = 0; i < changes.length; i += 2) {
            body.put((String) changes[i], changes[i + 1]);
        }
        return body;
    }

    @Test
    void AC_CAT_01_productWithoutNameIsRejectedAndNothingSaved() {
        var owner = api.registerStore(ApiClient.uniqueLogin("cat01"));
        var response = api.post("/api/v1/products", owner.accessToken(), product(" ", "10.00"));
        assertThat(response.status()).isEqualTo(400);
        assertThat(response.code()).isEqualTo("VALIDATION_REQUIRED");
        assertThat(response.body().path("errors").get(0).path("field").asString()).isEqualTo("name");
        assertThat(api.get("/api/v1/products", owner.accessToken()).body().path("totalItems").asLong()).isZero();
    }

    @Test
    void AC_CAT_02_priceRulesAreEnforcedByApi() {
        var owner = api.registerStore(ApiClient.uniqueLogin("cat02"));
        assertThat(api.post("/api/v1/products", owner.accessToken(), product("Хлеб", "0")).code()).isEqualTo("VALIDATION_PRICE");
        assertThat(api.post("/api/v1/products", owner.accessToken(), product("Хлеб", "1000000.01")).code())
                .isEqualTo("VALIDATION_PRICE");
        assertThat(api.post("/api/v1/products", owner.accessToken(), product("Хлеб", "25.555")).code())
                .isEqualTo("VALIDATION_AMOUNT");
    }

    @Test
    void AC_CAT_04_priceChangeIsRecordedInHistoryAndAudit() {
        var owner = api.registerStore(ApiClient.uniqueLogin("cat04"));
        JsonNode milk = create(owner.accessToken(), product("Молоко 1 л", "50.00"));
        var updated = api.put("/api/v1/products/" + milk.path("id").asLong(), owner.accessToken(),
                update(milk, "retailPrice", "55.00"));
        assertThat(updated.status()).as(updated.raw()).isEqualTo(200);
        assertThat(updated.body().path("retailPrice").asString()).isEqualTo("55.00");

        JsonNode history = api.get("/api/v1/products/" + milk.path("id").asLong() + "/price-history",
                owner.accessToken()).body();
        assertThat(history).hasSize(2);
        assertThat(history.get(0).path("oldPrice").asString()).isEqualTo("50.00");
        assertThat(history.get(0).path("newPrice").asString()).isEqualTo("55.00");
        assertThat(history.get(1).path("oldPrice").isNull()).isTrue();
        assertThat(jdbc.queryForObject("select count(*) from audit_log where event_type = 'PRICE_CHANGED' and entity_id = ?",
                Long.class, milk.path("id").asLong())).isEqualTo(1);
    }

    @Test
    void staleVersionIsConflict() {
        var owner = api.registerStore(ApiClient.uniqueLogin("catver"));
        JsonNode milk = create(owner.accessToken(), product("Кефир", "45.00"));
        String path = "/api/v1/products/" + milk.path("id").asLong();
        assertThat(api.put(path, owner.accessToken(), update(milk, "name", "Кефир 1 л")).status()).isEqualTo(200);
        assertThat(api.put(path, owner.accessToken(), update(milk, "name", "Кефир 0,5 л")).code()).isEqualTo("VERSION_CONFLICT");
    }

    @Test
    void AC_CAT_05_archivedProductIsNotFoundAtTillAndComesBackAfterRestore() {
        var owner = api.registerStore(ApiClient.uniqueLogin("cat05"));
        JsonNode bread = create(owner.accessToken(), product("Хлеб", "25.00", "barcodes", List.of("4600682000501")));
        long id = bread.path("id").asLong();

        assertThat(api.get("/api/v1/products/lookup?barcode=4600682000501", owner.accessToken()).status()).isEqualTo(200);
        assertThat(api.post("/api/v1/products/" + id + "/archive", owner.accessToken(), null).body().path("active").asBoolean())
                .isFalse();
        assertThat(api.get("/api/v1/products/lookup?barcode=4600682000501", owner.accessToken()).status()).isEqualTo(404);
        // В списке «архив» товар остаётся доступен
        assertThat(api.get("/api/v1/products?active=false", owner.accessToken()).body().path("totalItems").asLong()).isEqualTo(1);

        assertThat(api.post("/api/v1/products/" + id + "/restore", owner.accessToken(), null).status()).isEqualTo(200);
        assertThat(api.get("/api/v1/products/lookup?barcode=4600682000501", owner.accessToken()).body().path("id").asLong())
                .isEqualTo(id);
    }

    @Test
    void AC_CAT_06_staffNeverReceivesCostFields() {
        var owner = api.registerStore(ApiClient.uniqueLogin("cat06"));
        var staff = api.createActiveStaff(owner, ApiClient.uniqueLogin("cat06.staff"));
        JsonNode created = create(owner.accessToken(), product("Сыр", "120.00", "barcodes", List.of("96385074")));
        long id = created.path("id").asLong();
        Set<String> costFields = Set.of("avgCost", "lastPurchasePrice", "markupPct", "stockValue");

        assertThat(fields(created)).containsAll(Set.of("avgCost", "lastPurchasePrice", "markupPct"));
        for (JsonNode response : List.of(
                api.get("/api/v1/products/" + id, staff.accessToken()).body(),
                api.get("/api/v1/products", staff.accessToken()).body().path("items").get(0),
                api.get("/api/v1/products/lookup?barcode=96385074", staff.accessToken()).body())) {
            assertThat(fields(response)).doesNotContainAnyElementsOf(costFields).contains("retailPrice");
        }
    }

    @Test
    void AC_CAT_07_unitIsLockedAfterFirstMovement() {
        var owner = api.registerStore(ApiClient.uniqueLogin("cat07"));
        JsonNode sugar = create(owner.accessToken(), product("Сахар", "90.00"));
        long id = sugar.path("id").asLong();
        catalog.markHasMovements(owner.storeId(), id);

        var response = api.put("/api/v1/products/" + id, owner.accessToken(), update(sugar, "unit", "KG"));
        assertThat(response.status()).isEqualTo(409);
        assertThat(response.code()).isEqualTo("UNIT_LOCKED");
        // Другие поля по-прежнему можно менять
        assertThat(api.put("/api/v1/products/" + id, owner.accessToken(), update(sugar, "name", "Сахар-песок")).status())
                .isEqualTo(200);
    }

    @Test
    void AC_CAT_09_concurrentCreationGivesUniqueSequentialCodes() throws Exception {
        var owner = api.registerStore(ApiClient.uniqueLogin("cat09"));
        List<Callable<Integer>> tasks = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            int n = i;
            tasks.add(() -> api.post("/api/v1/products", owner.accessToken(), product("Товар " + n, "10.00"))
                    .body().path("code").asInt());
        }
        Set<Integer> codes = new TreeSet<>();
        try (var pool = Executors.newFixedThreadPool(8)) {
            for (var future : pool.invokeAll(tasks)) {
                codes.add(future.get());
            }
        }
        assertThat(codes).containsExactly(1, 2, 3, 4, 5, 6, 7, 8);
    }

    @Test
    void AC_CATBC_01_duplicateBarcodeNamesTheOtherProduct() {
        var owner = api.registerStore(ApiClient.uniqueLogin("bc01"));
        create(owner.accessToken(), product("Кефир 1 л", "45.00", "barcodes", List.of("4600682000501")));
        var response = api.post("/api/v1/products", owner.accessToken(),
                product("Ряженка", "50.00", "barcodes", List.of("4600682000501")));
        assertThat(response.status()).isEqualTo(409);
        assertThat(response.code()).isEqualTo("BARCODE_DUPLICATE");
        assertThat(response.body().path("params").path("productName").asString()).isEqualTo("Кефир 1 л");
        assertThat(response.body().path("errors").get(0).path("field").asString()).isEqualTo("barcodes[0]");
        assertThat(api.get("/api/v1/products", owner.accessToken()).body().path("totalItems").asLong()).isEqualTo(1);
    }

    @Test
    void AC_CATBC_06_restoreFailsWhenBarcodeWasGivenToAnotherProduct() {
        var owner = api.registerStore(ApiClient.uniqueLogin("bc06"));
        JsonNode old = create(owner.accessToken(), product("Старый сок", "80.00", "barcodes", List.of("036000291452")));
        api.post("/api/v1/products/" + old.path("id").asLong() + "/archive", owner.accessToken(), null);
        create(owner.accessToken(), product("Новый сок", "85.00", "barcodes", List.of("036000291452")));

        var response = api.post("/api/v1/products/" + old.path("id").asLong() + "/restore", owner.accessToken(), null);
        assertThat(response.status()).isEqualTo(409);
        assertThat(response.code()).isEqualTo("BARCODE_DUPLICATE");
    }

    @Test
    void AC_CATBC_09_anyOfTwoBarcodesFindsTheSameProduct() {
        var owner = api.registerStore(ApiClient.uniqueLogin("bc09"));
        JsonNode water = create(owner.accessToken(), product("Вода 0,5 л", "30.00", "barcodes", List.of("96385074")));
        long id = water.path("id").asLong();
        var generated = api.post("/api/v1/products/" + id + "/barcodes/generate", owner.accessToken(), null);
        assertThat(generated.status()).isEqualTo(200);
        String internal = generated.body().path("barcodes").get(1).path("barcode").asString();
        assertThat(internal).startsWith("20").hasSize(13);

        for (String code : List.of("96385074", internal, String.valueOf(water.path("code").asInt()))) {
            assertThat(api.get("/api/v1/products/lookup?barcode=" + code, owner.accessToken()).body().path("id").asLong())
                    .as(code).isEqualTo(id);
        }
    }

    @Test
    void barcodeCanBeRemovedAndChecksumIsValidated() {
        var owner = api.registerStore(ApiClient.uniqueLogin("bcrm"));
        JsonNode tea = create(owner.accessToken(), product("Чай", "150.00"));
        long id = tea.path("id").asLong();
        assertThat(api.post("/api/v1/products/" + id + "/barcodes", owner.accessToken(), Map.of("barcode", "4870001234565"))
                .code()).isEqualTo("BARCODE_CHECKSUM");
        JsonNode added = api.post("/api/v1/products/" + id + "/barcodes", owner.accessToken(), Map.of("barcode", "ABC-1")).body();
        long barcodeId = added.path("barcodes").get(0).path("id").asLong();
        var removed = api.send("DELETE", "/api/v1/products/" + id + "/barcodes/" + barcodeId, owner.accessToken(), null, Map.of());
        assertThat(removed.status()).isEqualTo(200);
        assertThat(removed.body().path("barcodes")).isEmpty();
    }

    @Test
    void searchIgnoresCaseAndYoAndFindsByCodeAndBarcode() {
        var owner = api.registerStore(ApiClient.uniqueLogin("search"));
        create(owner.accessToken(), product("Мёд липовый", "400.00", "barcodes", List.of("ABC123")));
        create(owner.accessToken(), product("Молоко", "50.00"));

        assertThat(names(api.get("/api/v1/products?q=" + enc("МЕД"), owner.accessToken()).body())).containsExactly("Мёд липовый");
        assertThat(names(api.get("/api/v1/products?q=abc123", owner.accessToken()).body())).isEmpty();
        assertThat(names(api.get("/api/v1/products?q=ABC123", owner.accessToken()).body())).containsExactly("Мёд липовый");
        assertThat(names(api.get("/api/v1/products?q=2", owner.accessToken()).body())).containsExactly("Молоко");
        assertThat(names(api.get("/api/v1/products?q=" + enc("%"), owner.accessToken()).body())).isEmpty();
        assertThat(api.get("/api/v1/products?sort=avgCost,asc", owner.accessToken()).code()).isEqualTo("VALIDATION_SORT_FIELD");
        assertThat(names(api.get("/api/v1/products?sort=retailPrice,desc", owner.accessToken()).body()))
                .containsExactly("Мёд липовый", "Молоко");
    }

    @Test
    void productsOfAnotherStoreAreInvisible() {
        var first = api.registerStore(ApiClient.uniqueLogin("iso1"));
        var second = api.registerStore(ApiClient.uniqueLogin("iso2"));
        JsonNode mine = create(first.accessToken(), product("Масло", "200.00", "barcodes", List.of("ISO-1")));
        long id = mine.path("id").asLong();

        assertThat(api.get("/api/v1/products/" + id, second.accessToken()).status()).isEqualTo(404);
        assertThat(api.put("/api/v1/products/" + id, second.accessToken(), update(mine, "name", "Чужое")).status()).isEqualTo(404);
        assertThat(api.get("/api/v1/products/lookup?barcode=ISO-1", second.accessToken()).status()).isEqualTo(404);
        assertThat(api.get("/api/v1/products", second.accessToken()).body().path("totalItems").asLong()).isZero();
        // Тот же штрихкод в другом магазине — не дубликат
        create(second.accessToken(), product("Своё масло", "210.00", "barcodes", List.of("ISO-1")));
    }

    private static Set<String> fields(JsonNode node) {
        return new TreeSet<>(node.propertyNames());
    }

    private static List<String> names(JsonNode page) {
        assertThat(page.has("items")).as(page.toString()).isTrue();
        List<String> names = new ArrayList<>();
        page.path("items").forEach(item -> names.add(item.path("name").asString()));
        return names;
    }

    private static String enc(String text) {
        return java.net.URLEncoder.encode(text, java.nio.charset.StandardCharsets.UTF_8);
    }
}
