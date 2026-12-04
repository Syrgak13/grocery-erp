package kg.groceryerp.suppliers;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import kg.groceryerp.support.ApiClient;
import kg.groceryerp.support.ApiIntegrationTest;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** Поставщики: AC-SUP-01, 02, 04, 05 (FR-041–043, FR-047). */
class SupplierIT extends ApiIntegrationTest {

    private JsonNode create(String token, Map<String, Object> body) {
        var response = api.post("/api/v1/suppliers", token, body);
        assertThat(response.status()).as(response.raw()).isEqualTo(201);
        return response.body();
    }

    @Test
    void AC_SUP_01_nameIsRequiredAndDuplicateNameIsOnlyAWarning() {
        var owner = api.registerStore(ApiClient.uniqueLogin("sup01"));
        var blank = api.post("/api/v1/suppliers", owner.accessToken(), Map.of("name", "  "));
        assertThat(blank.status()).isEqualTo(400);
        assertThat(blank.code()).isEqualTo("VALIDATION_REQUIRED");

        JsonNode first = create(owner.accessToken(), Map.of("name", "ОсОО Шоро", "leadTimeDays", 2, "orderCycleDays", 7));
        assertThat(first.path("duplicateName").asBoolean()).isFalse();
        JsonNode second = create(owner.accessToken(), Map.of("name", "осоо шоро"));
        assertThat(second.path("duplicateName").asBoolean()).isTrue();
        assertThat(api.get("/api/v1/suppliers", owner.accessToken()).body()).hasSize(2);
    }

    @Test
    void AC_SUP_02_rangesAreCheckedByApi() {
        var owner = api.registerStore(ApiClient.uniqueLogin("sup02"));
        assertThat(api.post("/api/v1/suppliers", owner.accessToken(), Map.of("name", "А", "leadTimeDays", 61)).code())
                .isEqualTo("VALIDATION_RANGE");
        assertThat(api.post("/api/v1/suppliers", owner.accessToken(), Map.of("name", "А", "orderCycleDays", 0)).code())
                .isEqualTo("VALIDATION_RANGE");
    }

    @Test
    void AC_SUP_04_staffSeesOnlyIdAndName() {
        var owner = api.registerStore(ApiClient.uniqueLogin("sup04"));
        var staff = api.createActiveStaff(owner, ApiClient.uniqueLogin("sup04.staff"));
        create(owner.accessToken(), Map.of("name", "Бишкек Сүт", "contactPerson", "Айбек", "phone", "+996555000111",
                "leadTimeDays", 1, "orderCycleDays", 3));
        JsonNode list = api.get("/api/v1/suppliers", staff.accessToken()).body();
        assertThat(list).hasSize(1);
        assertThat(new TreeSet<>(list.get(0).propertyNames())).isEqualTo(new TreeSet<>(Set.of("id", "name")));
        // Владелец видит всё
        assertThat(api.get("/api/v1/suppliers", owner.accessToken()).body().get(0).path("phone").asString())
                .isEqualTo("+996555000111");
    }

    @Test
    void AC_SUP_05_archivedSupplierCannotBeChosenButHistoryStays() {
        var owner = api.registerStore(ApiClient.uniqueLogin("sup05"));
        long supplier = create(owner.accessToken(), Map.of("name", "Старый поставщик")).path("supplier").path("id").asLong();
        long product = api.post("/api/v1/products", owner.accessToken(), Map.of("name", "Вода", "unit", "PCS",
                "retailPrice", "30.00", "trackExpiry", false)).body().path("id").asLong();
        var draft = api.post("/api/v1/purchases", owner.accessToken(), Map.of("supplierId", supplier,
                "lines", List.of(Map.of("productId", product, "quantity", "5", "unitCost", "20"))));
        assertThat(draft.status()).as(draft.raw()).isEqualTo(201);
        long purchaseId = draft.body().path("id").asLong();

        assertThat(api.post("/api/v1/suppliers/" + supplier + "/archive", owner.accessToken(), null).body()
                .path("active").asBoolean()).isFalse();
        // В списке по умолчанию архивного нет, с includeArchived — есть
        assertThat(api.get("/api/v1/suppliers", owner.accessToken()).body()).isEmpty();
        assertThat(api.get("/api/v1/suppliers?includeArchived=true", owner.accessToken()).body()).hasSize(1);

        var rejected = api.post("/api/v1/purchases", owner.accessToken(), Map.of("supplierId", supplier, "lines", List.of()));
        assertThat(rejected.status()).isEqualTo(422);
        assertThat(rejected.code()).isEqualTo("SUPPLIER_ARCHIVED");
        // Прошлый документ доступен и показывает поставщика
        JsonNode old = api.get("/api/v1/purchases/" + purchaseId, owner.accessToken()).body();
        assertThat(old.path("supplier").path("name").asString()).isEqualTo("Старый поставщик");

        assertThat(api.post("/api/v1/suppliers/" + supplier + "/restore", owner.accessToken(), null).body()
                .path("active").asBoolean()).isTrue();
    }

    @Test
    void staleVersionIsConflict() {
        var owner = api.registerStore(ApiClient.uniqueLogin("supver"));
        JsonNode supplier = create(owner.accessToken(), Map.of("name", "Нан")).path("supplier");
        String path = "/api/v1/suppliers/" + supplier.path("id").asLong();
        long version = supplier.path("version").asLong();
        assertThat(api.put(path, owner.accessToken(), Map.of("name", "Нан 1", "version", version)).status()).isEqualTo(200);
        assertThat(api.put(path, owner.accessToken(), Map.of("name", "Нан 2", "version", version)).code())
                .isEqualTo("VERSION_CONFLICT");
    }
}
