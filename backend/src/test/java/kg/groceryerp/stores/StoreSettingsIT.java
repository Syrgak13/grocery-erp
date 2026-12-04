package kg.groceryerp.stores;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.Map;
import kg.groceryerp.support.ApiClient;
import kg.groceryerp.support.ApiIntegrationTest;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** AC-STORE-03, AC-STORE-08, FR-011, FR-012, API.md §1.4: настройки, неизменяемые поля, версия, DTO по ролям. */
class StoreSettingsIT extends ApiIntegrationTest {

    @Test
    void ownerUpdatesSettingsAndVersionIncreases() {
        var owner = api.registerStore(ApiClient.uniqueLogin("set"));
        JsonNode store = api.get("/api/v1/store", owner.accessToken()).body();
        Map<String, Object> body = updateFrom(store);
        body.put("staffDiscountLimitPct", "15.00");
        body.put("phone", "+996 555 123 456");

        var updated = api.put("/api/v1/store", owner.accessToken(), body);

        assertThat(updated.status()).isEqualTo(200);
        assertThat(updated.body().path("staffDiscountLimitPct").asString()).isEqualTo("15.00");
        assertThat(updated.body().path("phone").asString()).isEqualTo("+996 555 123 456");
        assertThat(updated.body().path("version").asLong()).isEqualTo(store.path("version").asLong() + 1);
    }

    @Test
    void staleVersionIsConflict() {
        var owner = api.registerStore(ApiClient.uniqueLogin("ver"));
        JsonNode store = api.get("/api/v1/store", owner.accessToken()).body();
        Map<String, Object> first = updateFrom(store);
        first.put("returnWindowDays", 7);
        assertThat(api.put("/api/v1/store", owner.accessToken(), first).status()).isEqualTo(200);

        Map<String, Object> second = updateFrom(store); // старая версия
        second.put("returnWindowDays", 3);
        var conflict = api.put("/api/v1/store", owner.accessToken(), second);

        assertThat(conflict.status()).isEqualTo(409);
        assertThat(conflict.code()).isEqualTo("VERSION_CONFLICT");
    }

    @Test
    void AC_STORE_03_currencyAndTimeZoneAreNotEditable() {
        var owner = api.registerStore(ApiClient.uniqueLogin("cur"));
        JsonNode store = api.get("/api/v1/store", owner.accessToken()).body();

        Map<String, Object> currency = updateFrom(store);
        currency.put("currency", "USD");
        var currencyResponse = api.put("/api/v1/store", owner.accessToken(), currency);
        Map<String, Object> zone = updateFrom(store);
        zone.put("timeZone", "Europe/Moscow");
        var zoneResponse = api.put("/api/v1/store", owner.accessToken(), zone);

        assertThat(currencyResponse.status()).isEqualTo(400);
        assertThat(currencyResponse.code()).isEqualTo("FIELD_NOT_EDITABLE");
        assertThat(currencyResponse.body().path("errors").get(0).path("field").asString()).isEqualTo("currency");
        assertThat(zoneResponse.code()).isEqualTo("FIELD_NOT_EDITABLE");
        JsonNode after = api.get("/api/v1/store", owner.accessToken()).body();
        assertThat(after.path("currency").asString()).isEqualTo("KGS");
        assertThat(after.path("timeZone").asString()).isEqualTo("Asia/Bishkek");
        assertThat(after.path("version").asLong()).isEqualTo(store.path("version").asLong());
    }

    @Test
    void AC_STORE_08_thresholdsMustIncrease() {
        var owner = api.registerStore(ApiClient.uniqueLogin("thr"));
        Map<String, Object> body = updateFrom(api.get("/api/v1/store", owner.accessToken()).body());
        body.put("expiryT1Days", 7);
        body.put("expiryT2Days", 3);
        body.put("expiryT3Days", 14);

        var response = api.put("/api/v1/store", owner.accessToken(), body);

        assertThat(response.status()).isEqualTo(400);
        assertThat(response.code()).isEqualTo("VALIDATION_THRESHOLD_ORDER");
        assertThat(response.body().path("errors").get(0).path("field").asString()).isEqualTo("expiryT2Days");
    }

    @Test
    void outOfRangeDiscountIsValidationError() {
        var owner = api.registerStore(ApiClient.uniqueLogin("rng"));
        Map<String, Object> body = updateFrom(api.get("/api/v1/store", owner.accessToken()).body());
        body.put("staffDiscountLimitPct", "50.01");

        var response = api.put("/api/v1/store", owner.accessToken(), body);

        assertThat(response.status()).isEqualTo(400);
        assertThat(response.body().path("errors").get(0).path("field").asString()).isEqualTo("staffDiscountLimitPct");
        assertThat(response.body().path("errors").get(0).path("code").asString()).isEqualTo("VALIDATION_RANGE");
    }

    @Test
    void staffSeesReducedStoreViewAndCannotUpdate() {
        var owner = api.registerStore(ApiClient.uniqueLogin("own"));
        var staff = api.createActiveStaff(owner, ApiClient.uniqueLogin("view"));

        JsonNode view = api.get("/api/v1/store", staff.accessToken()).body();

        assertThat(view.path("name").asString()).startsWith("Магазин");
        assertThat(view.path("staffDiscountLimitPct").asString()).isEqualTo("10.00");
        assertThat(view.has("phone")).isFalse();
        assertThat(view.has("version")).isFalse();
        assertThat(view.has("defaultLeadTimeDays")).isFalse();
        var update = api.put("/api/v1/store", staff.accessToken(),
                updateFrom(api.get("/api/v1/store", owner.accessToken()).body()));
        assertThat(update.status()).isEqualTo(403);
    }

    static Map<String, Object> updateFrom(JsonNode store) {
        Map<String, Object> body = new LinkedHashMap<>();
        for (String field : new String[] {"name", "address", "phone"}) {
            if (!store.path(field).isNull() && !store.path(field).isMissingNode()) {
                body.put(field, store.path(field).asString());
            }
        }
        body.put("blockOnExpiryDay", store.path("blockOnExpiryDay").asBoolean());
        for (String field : new String[] {"expiryT1Days", "expiryT2Days", "expiryT3Days", "riskWindowDays",
                "returnWindowDays", "defaultLeadTimeDays", "defaultOrderCycleDays", "defaultSafetyDays",
                "overdueOrderIgnoreDays"}) {
            body.put(field, store.path(field).asInt());
        }
        body.put("staffDiscountLimitPct", store.path("staffDiscountLimitPct").asString());
        body.put("version", store.path("version").asLong());
        return body;
    }
}
