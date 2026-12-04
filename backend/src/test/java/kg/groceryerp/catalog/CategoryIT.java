package kg.groceryerp.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import kg.groceryerp.support.ApiClient;
import kg.groceryerp.support.ApiIntegrationTest;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** Категории: AC-CATBC-04, 05, 08 (FR-031, FR-032, FR-038). */
class CategoryIT extends ApiIntegrationTest {

    private long category(String token, Long parentId, String name) {
        var body = new java.util.HashMap<String, Object>();
        body.put("name", name);
        body.put("parentId", parentId);
        var response = api.post("/api/v1/categories", token, body);
        assertThat(response.status()).as(response.raw()).isEqualTo(201);
        return response.body().path("id").asLong();
    }

    private long product(String token, String name, long categoryId) {
        return api.post("/api/v1/products", token,
                Map.of("name", name, "unit", "PCS", "retailPrice", "10.00", "categoryId", categoryId)).body().path("id").asLong();
    }

    @Test
    void AC_CATBC_04_thirdLevelIsRejected() {
        var owner = api.registerStore(ApiClient.uniqueLogin("cbc04"));
        long dairy = category(owner.accessToken(), null, "Молочные");
        long cheese = category(owner.accessToken(), dairy, "Сыры");
        var response = api.post("/api/v1/categories", owner.accessToken(), Map.of("name", "Твёрдые", "parentId", cheese));
        assertThat(response.status()).isEqualTo(422);
        assertThat(response.code()).isEqualTo("CATEGORY_DEPTH");
    }

    @Test
    void siblingNamesAreUniqueIgnoringCase() {
        var owner = api.registerStore(ApiClient.uniqueLogin("cname"));
        category(owner.accessToken(), null, "Напитки");
        assertThat(api.post("/api/v1/categories", owner.accessToken(), Map.of("name", "НАПИТКИ")).code())
                .isEqualTo("CATEGORY_NAME_TAKEN");
    }

    @Test
    void AC_CATBC_05_categoryWithActiveProductsCannotBeArchived() {
        var owner = api.registerStore(ApiClient.uniqueLogin("cbc05"));
        long bakery = category(owner.accessToken(), null, "Хлеб");
        long product = product(owner.accessToken(), "Батон", bakery);

        var refused = api.post("/api/v1/categories/" + bakery + "/archive", owner.accessToken(), null);
        assertThat(refused.status()).isEqualTo(409);
        assertThat(refused.code()).isEqualTo("CATEGORY_NOT_EMPTY");

        api.post("/api/v1/products/" + product + "/archive", owner.accessToken(), null);
        assertThat(api.post("/api/v1/categories/" + bakery + "/archive", owner.accessToken(), null).status()).isEqualTo(204);
        assertThat(api.get("/api/v1/categories", owner.accessToken()).body()).isEmpty();
    }

    @Test
    void AC_CATBC_08_filterByCategoryIncludesSubcategories() {
        var owner = api.registerStore(ApiClient.uniqueLogin("cbc08"));
        long dairy = category(owner.accessToken(), null, "Молочные");
        long cheese = category(owner.accessToken(), dairy, "Сыры");
        long drinks = category(owner.accessToken(), null, "Напитки");
        product(owner.accessToken(), "Молоко", dairy);
        product(owner.accessToken(), "Сыр", cheese);
        product(owner.accessToken(), "Сок", drinks);

        JsonNode page = api.get("/api/v1/products?categoryId=" + dairy, owner.accessToken()).body();
        assertThat(page.path("totalItems").asLong()).isEqualTo(2);
        assertThat(api.get("/api/v1/products?categoryId=" + cheese, owner.accessToken()).body().path("totalItems").asLong())
                .isEqualTo(1);
    }

    @Test
    void categoryOfAnotherStoreCannotBeUsed() {
        var first = api.registerStore(ApiClient.uniqueLogin("ciso1"));
        var second = api.registerStore(ApiClient.uniqueLogin("ciso2"));
        long foreign = category(first.accessToken(), null, "Чужая");
        var response = api.post("/api/v1/products", second.accessToken(),
                Map.of("name", "Товар", "unit", "PCS", "retailPrice", "10.00", "categoryId", foreign));
        assertThat(response.status()).isEqualTo(404);
        assertThat(api.post("/api/v1/categories/" + foreign + "/archive", second.accessToken(), null).status()).isEqualTo(404);
    }
}
