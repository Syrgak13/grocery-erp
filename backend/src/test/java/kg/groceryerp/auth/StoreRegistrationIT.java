package kg.groceryerp.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.Map;
import kg.groceryerp.support.ApiClient;
import kg.groceryerp.support.ApiIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** AC-AUTH-06, AC-AUTH-07, FR-009, FR-012, SECURITY §2.1: регистрация магазина и правила пароля. */
class StoreRegistrationIT extends ApiIntegrationTest {

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void AC_AUTH_06_registrationCreatesStoreOwnerAndDefaults() {
        String login = ApiClient.uniqueLogin("reg");
        var owner = api.registerStore(login);

        assertThat(owner.me().path("role").asString()).isEqualTo("OWNER");
        assertThat(owner.me().path("store").path("currency").asString()).isEqualTo("KGS");
        assertThat(owner.me().path("store").path("timeZone").asString()).isEqualTo("Asia/Bishkek");
        var row = jdbc.queryForMap("select s.currency, s.time_zone, st.expiry_t1_days, st.expiry_t2_days,"
                + " st.expiry_t3_days, st.staff_discount_limit_pct::text as pct from store s"
                + " join store_settings st on st.store_id = s.id where s.id = ?", owner.storeId());
        assertThat(row).containsEntry("currency", "KGS").containsEntry("time_zone", "Asia/Bishkek")
                .containsEntry("pct", "10.00");
        assertThat(((Number) row.get("expiry_t1_days")).intValue()).isEqualTo(3);
        assertThat(jdbc.queryForObject("select count(*) from audit_log where store_id = ? and event_type = 'STORE_REGISTERED'",
                Long.class, owner.storeId())).isEqualTo(1L);
    }

    @Test
    void AC_AUTH_06_sameLoginInAnyCaseIsTaken() {
        String login = ApiClient.uniqueLogin("taken");
        api.registerStore(login);

        var again = api.post("/api/v1/stores/register", null, request(login.toUpperCase(), ApiClient.STRONG_PASSWORD));

        assertThat(again.status()).isEqualTo(409);
        assertThat(again.code()).isEqualTo("USERNAME_TAKEN");
        assertThat(again.body().path("errors").get(0).path("field").asString()).isEqualTo("login");
    }

    @Test
    void AC_AUTH_07_sevenCharacterPasswordIsRejectedAndNothingSaved() {
        long storesBefore = jdbc.queryForObject("select count(*) from store", Long.class);
        String login = ApiClient.uniqueLogin("short");

        var response = api.post("/api/v1/stores/register", null, request(login, "Abc-123"));

        assertThat(response.status()).isEqualTo(400);
        assertThat(response.code()).isEqualTo("VALIDATION_PASSWORD_LENGTH");
        assertThat(response.body().path("errors").get(0).path("field").asString()).isEqualTo("password");
        assertThat(response.body().path("message").asString()).contains("от 8 до 128");
        assertThat(jdbc.queryForObject("select count(*) from store", Long.class)).isEqualTo(storesBefore);
        assertThat(jdbc.queryForObject("select count(*) from app_user where login = ?", Long.class, login)).isZero();
    }

    @Test
    void commonPasswordAndPasswordEqualToLoginAreRejected() {
        String login = ApiClient.uniqueLogin("weak");
        assertThat(api.post("/api/v1/stores/register", null, request(login, "QwertyUiop")).code())
                .isEqualTo("PASSWORD_TOO_COMMON");
        assertThat(api.post("/api/v1/stores/register", null, request(login, login.toUpperCase())).code())
                .isEqualTo("PASSWORD_EQUALS_LOGIN");
    }

    @Test
    void currencyAndTimeZoneAreNotAccepted() {
        Map<String, Object> body = request(ApiClient.uniqueLogin("cur"), ApiClient.STRONG_PASSWORD);
        body.put("currency", "USD");
        var response = api.post("/api/v1/stores/register", null, body);
        assertThat(response.status()).isEqualTo(400);
        assertThat(response.body().path("errors").get(0).path("field").asString()).isEqualTo("currency");
    }

    @Test
    void termsMustBeAccepted() {
        Map<String, Object> body = request(ApiClient.uniqueLogin("terms"), ApiClient.STRONG_PASSWORD);
        body.put("acceptTerms", false);
        var response = api.post("/api/v1/stores/register", null, body);
        assertThat(response.status()).isEqualTo(400);
        assertThat(response.body().path("errors").get(0).path("code").asString()).isEqualTo("VALIDATION_REQUIRED");
    }

    static Map<String, Object> request(String login, String password) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("storeName", "Магазин у дома");
        body.put("ownerFullName", "Айгуль Асанова");
        body.put("login", login);
        body.put("password", password);
        body.put("acceptTerms", true);
        return body;
    }
}
