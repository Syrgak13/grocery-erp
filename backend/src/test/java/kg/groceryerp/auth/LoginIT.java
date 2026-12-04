package kg.groceryerp.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import kg.groceryerp.support.ApiClient;
import kg.groceryerp.support.ApiIntegrationTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.jdbc.core.JdbcTemplate;

/** AC-AUTH-01, NFR-031, SECURITY §2.2: вход OWNER и STAFF, cookie, один ответ для неверного логина и пароля. */
@ExtendWith(OutputCaptureExtension.class)
class LoginIT extends ApiIntegrationTest {

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void AC_AUTH_01_ownerAndStaffLogInAndGetTheirRole(CapturedOutput output) {
        String ownerLogin = ApiClient.uniqueLogin("owner");
        api.registerStore(ownerLogin);
        var owner = api.loginOk(ownerLogin, ApiClient.STRONG_PASSWORD);
        String staffLogin = ApiClient.uniqueLogin("kassir");
        api.createActiveStaff(owner, staffLogin);

        var ownerResponse = api.login(ownerLogin, ApiClient.STRONG_PASSWORD);
        var staffResponse = api.login(staffLogin.toUpperCase(), ApiClient.STRONG_PASSWORD);

        assertThat(ownerResponse.status()).isEqualTo(200);
        assertThat(ownerResponse.body().path("user").path("role").asString()).isEqualTo("OWNER");
        assertThat(ownerResponse.body().path("expiresIn").asLong()).isEqualTo(900);
        assertThat(ownerResponse.body().path("accessToken").asString()).startsWith("eyJ");
        assertThat(staffResponse.status()).isEqualTo(200);
        assertThat(staffResponse.body().path("user").path("role").asString()).isEqualTo("STAFF");
        assertThat(staffResponse.body().path("user").path("permissions").size()).isZero();
        assertThat(staffResponse.body().path("user").path("businessDate").asString()).matches("\\d{4}-\\d{2}-\\d{2}");

        String cookie = ownerResponse.header("Set-Cookie").orElseThrow();
        assertThat(cookie).startsWith("refresh_token=")
                .contains("HttpOnly").contains("Secure").contains("SameSite=Strict").contains("Path=/api/v1/auth");

        // NFR-031: пароль не попадает в журнал приложения
        assertThat(output.getAll()).doesNotContain(ApiClient.STRONG_PASSWORD);
    }

    @Test
    void passwordIsStoredAsArgon2idHash() {
        String login = ApiClient.uniqueLogin("hash");
        api.registerStore(login);
        String hash = jdbc.queryForObject("select password_hash from app_user where login = ?", String.class, login);
        assertThat(hash).startsWith("$argon2id$v=19$m=19456,t=2,p=1$").doesNotContain(ApiClient.STRONG_PASSWORD);
    }

    @Test
    void wrongPasswordAndUnknownLoginGiveSameAnswer() {
        String login = ApiClient.uniqueLogin("same");
        api.registerStore(login);

        var wrongPassword = api.login(login, "not-the-password");
        var unknownLogin = api.login(ApiClient.uniqueLogin("nobody"), "not-the-password");

        assertThat(wrongPassword.status()).isEqualTo(401);
        assertThat(unknownLogin.status()).isEqualTo(401);
        assertThat(wrongPassword.code()).isEqualTo("AUTH_INVALID_CREDENTIALS");
        assertThat(unknownLogin.code()).isEqualTo("AUTH_INVALID_CREDENTIALS");
        assertThat(wrongPassword.body().path("message").asString())
                .isEqualTo(unknownLogin.body().path("message").asString());
    }

    @Test
    void loginAttemptsAreAudited() {
        String login = ApiClient.uniqueLogin("audit");
        var owner = api.registerStore(login);
        api.login(login, "wrong-password-1");
        api.loginOk(login, ApiClient.STRONG_PASSWORD);

        var events = jdbc.queryForList(
                "select event_type from audit_log where user_id = ? and event_type like 'LOGIN%' order by id",
                String.class, owner.userId());
        assertThat(events).containsExactly("LOGIN_FAILED", "LOGIN_SUCCESS");
        String details = jdbc.queryForObject(
                "select new_value::text from audit_log where user_id = ? and event_type = 'LOGIN_FAILED'",
                String.class, owner.userId());
        assertThat(details).contains("BAD_PASSWORD").doesNotContain("wrong-password-1");
    }

    @Test
    void unknownFieldInBodyIsRejected() {
        var response = api.post("/api/v1/auth/login", null,
                Map.of("login", "someone", "password", "x", "storeId", 1));
        assertThat(response.status()).isEqualTo(400);
        assertThat(response.code()).isEqualTo("VALIDATION_FORMAT");
        assertThat(response.body().path("errors").get(0).path("field").asString()).isEqualTo("storeId");
    }
}
