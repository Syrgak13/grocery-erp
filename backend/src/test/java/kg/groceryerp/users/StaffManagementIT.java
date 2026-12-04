package kg.groceryerp.users;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import kg.groceryerp.support.ApiClient;
import kg.groceryerp.support.ApiIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** AC-STORE-01, 02, 04, 06, FR-013–FR-018: сотрудники, лимит, последний владелец, временный пароль. */
class StaffManagementIT extends ApiIntegrationTest {

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void AC_STORE_01_createdStaffCanLogInWithStaffRoleAndNoPermissions() {
        var owner = api.registerStore(ApiClient.uniqueLogin("o"));
        String login = ApiClient.uniqueLogin("k");

        var created = api.post("/api/v1/users", owner.accessToken(),
                Map.of("fullName", "Нурлан Касымов", "login", login, "temporaryPassword", "Vremennyi-77"));

        assertThat(created.status()).isEqualTo(201);
        assertThat(created.header("Location")).hasValue("/api/v1/users/" + created.body().path("id").asLong());
        assertThat(created.body().path("role").asString()).isEqualTo("STAFF");
        assertThat(created.body().path("permissions").size()).isZero();
        assertThat(created.body().path("mustChangePassword").asBoolean()).isTrue();
        assertThat(created.body().has("passwordHash")).isFalse();

        var login1 = api.login(login, "Vremennyi-77");
        assertThat(login1.status()).isEqualTo(200);
        assertThat(login1.body().path("user").path("role").asString()).isEqualTo("STAFF");
        assertThat(login1.body().path("user").path("mustChangePassword").asBoolean()).isTrue();
    }

    @Test
    void temporaryPasswordAllowsOnlyProfileAndPasswordChange() {
        var owner = api.registerStore(ApiClient.uniqueLogin("o"));
        String login = ApiClient.uniqueLogin("tmp");
        api.post("/api/v1/users", owner.accessToken(),
                Map.of("fullName", "Временный", "login", login, "temporaryPassword", "Vremennyi-77"));
        var temporary = api.loginOk(login, "Vremennyi-77");

        assertThat(api.get("/api/v1/auth/me", temporary.accessToken()).status()).isEqualTo(200);
        var store = api.get("/api/v1/store", temporary.accessToken());
        assertThat(store.status()).isEqualTo(403);
        assertThat(store.code()).isEqualTo("AUTH_PASSWORD_CHANGE_REQUIRED");

        var changed = api.post("/api/v1/auth/change-password", temporary.accessToken(),
                Map.of("currentPassword", "Vremennyi-77", "newPassword", ApiClient.STRONG_PASSWORD));
        assertThat(changed.status()).isEqualTo(200);
        String fresh = changed.body().path("accessToken").asString();
        assertThat(changed.body().path("user").path("mustChangePassword").asBoolean()).isFalse();
        assertThat(api.get("/api/v1/store", fresh).status()).isEqualTo(200);
        // FR-006: сеанс с временным паролем завершён
        assertThat(api.get("/api/v1/auth/me", temporary.accessToken()).status()).isEqualTo(401);
    }

    @Test
    void changePasswordChecksCurrentPassword() {
        String login = ApiClient.uniqueLogin("chg");
        var owner = api.registerStore(login);
        var wrong = api.post("/api/v1/auth/change-password", owner.accessToken(),
                Map.of("currentPassword", "nope-nope", "newPassword", "Novyi-Parol-2026")); // gitleaks:allow тестовый пароль
        assertThat(wrong.status()).isEqualTo(400);
        assertThat(wrong.code()).isEqualTo("PASSWORD_CURRENT_INVALID");
        assertThat(wrong.body().path("errors").get(0).path("field").asString()).isEqualTo("currentPassword");

        var same = api.post("/api/v1/auth/change-password", owner.accessToken(),
                Map.of("currentPassword", ApiClient.STRONG_PASSWORD, "newPassword", ApiClient.STRONG_PASSWORD));
        assertThat(same.code()).isEqualTo("PASSWORD_SAME_AS_CURRENT");

        var tooShort = api.post("/api/v1/auth/change-password", owner.accessToken(),
                Map.of("currentPassword", ApiClient.STRONG_PASSWORD, "newPassword", "Abc-123"));
        assertThat(tooShort.code()).isEqualTo("VALIDATION_PASSWORD_LENGTH");
    }

    @Test
    void AC_STORE_02_deactivatedStaffGetsUserInactiveOnlyWithCorrectPassword() {
        var owner = api.registerStore(ApiClient.uniqueLogin("o"));
        String login = ApiClient.uniqueLogin("off");
        var staff = api.createActiveStaff(owner, login);

        var deactivated = api.post("/api/v1/users/" + staff.userId() + "/deactivate", owner.accessToken(), null);
        assertThat(deactivated.status()).isEqualTo(200);
        assertThat(deactivated.body().path("active").asBoolean()).isFalse();

        var correct = api.login(login, ApiClient.STRONG_PASSWORD);
        assertThat(correct.status()).isEqualTo(401);
        assertThat(correct.code()).isEqualTo("AUTH_USER_INACTIVE");
        // D-054: при неверном пароле существование и статус учётной записи не раскрываются
        assertThat(api.login(login, "wrong-password").code()).isEqualTo("AUTH_INVALID_CREDENTIALS");
        // FR-014: запись не удалена — имя остаётся для отчётов
        assertThat(jdbc.queryForObject("select full_name from app_user where id = ?", String.class, staff.userId()))
                .startsWith("Кассир");

        assertThat(api.post("/api/v1/users/" + staff.userId() + "/activate", owner.accessToken(), null).status())
                .isEqualTo(200);
        assertThat(api.login(login, ApiClient.STRONG_PASSWORD).status()).isEqualTo(200);
    }

    @Test
    void AC_STORE_04_eleventhActiveAccountIsRejected() {
        var owner = api.registerStore(ApiClient.uniqueLogin("o"));
        for (int i = 0; i < 9; i++) {
            var created = api.post("/api/v1/users", owner.accessToken(), Map.of("fullName", "Сотрудник " + i,
                    "login", ApiClient.uniqueLogin("s"), "temporaryPassword", "Vremennyi-77"));
            assertThat(created.status()).isEqualTo(201);
        }
        var list = api.get("/api/v1/users", owner.accessToken());
        assertThat(list.body().path("activeCount").asLong()).isEqualTo(10);
        assertThat(list.body().path("activeLimit").asInt()).isEqualTo(10);

        var eleventh = api.post("/api/v1/users", owner.accessToken(), Map.of("fullName", "Лишний",
                "login", ApiClient.uniqueLogin("s"), "temporaryPassword", "Vremennyi-77"));
        assertThat(eleventh.status()).isEqualTo(422);
        assertThat(eleventh.code()).isEqualTo("USER_LIMIT_REACHED");
        assertThat(eleventh.body().path("params").path("limit").asInt()).isEqualTo(10);

        // Отключённая запись освобождает место, а включить её обратно сверх лимита нельзя
        long someone = list.body().path("items").valueStream()
                .filter(item -> item.path("role").asString().equals("STAFF"))
                .findFirst().orElseThrow().path("id").asLong();
        api.post("/api/v1/users/" + someone + "/deactivate", owner.accessToken(), null);
        var created = api.post("/api/v1/users", owner.accessToken(), Map.of("fullName", "Новый",
                "login", ApiClient.uniqueLogin("s"), "temporaryPassword", "Vremennyi-77"));
        assertThat(created.status()).isEqualTo(201);
        assertThat(api.post("/api/v1/users/" + someone + "/activate", owner.accessToken(), null).code())
                .isEqualTo("USER_LIMIT_REACHED");
    }

    @Test
    void AC_STORE_06_onlyOwnerCannotDeactivateThemselves() {
        var owner = api.registerStore(ApiClient.uniqueLogin("o"));

        var response = api.post("/api/v1/users/" + owner.userId() + "/deactivate", owner.accessToken(), null);

        assertThat(response.status()).isEqualTo(409);
        assertThat(response.code()).isEqualTo("LAST_OWNER");
        assertThat(jdbc.queryForObject("select active from app_user where id = ?", Boolean.class, owner.userId()))
                .isTrue();
        assertThat(api.get("/api/v1/auth/me", owner.accessToken()).status()).isEqualTo(200);
    }

    @Test
    void resetPasswordGivesTemporaryPasswordOnce() {
        var owner = api.registerStore(ApiClient.uniqueLogin("o"));
        String login = ApiClient.uniqueLogin("rst");
        var staff = api.createActiveStaff(owner, login);

        var reset = api.post("/api/v1/users/" + staff.userId() + "/reset-password", owner.accessToken(), null);

        assertThat(reset.status()).isEqualTo(200);
        String temporary = reset.body().path("temporaryPassword").asString();
        assertThat(temporary).hasSize(12);
        assertThat(api.login(login, ApiClient.STRONG_PASSWORD).code()).isEqualTo("AUTH_INVALID_CREDENTIALS");
        var withTemporary = api.login(login, temporary);
        assertThat(withTemporary.status()).isEqualTo(200);
        assertThat(withTemporary.body().path("user").path("mustChangePassword").asBoolean()).isTrue();

        // Пароль владельца через HTTP не сбрасывается (D-011)
        var ownerReset = api.post("/api/v1/users/" + owner.userId() + "/reset-password", owner.accessToken(), null);
        assertThat(ownerReset.status()).isEqualTo(422);
        assertThat(ownerReset.code()).isEqualTo("USER_NOT_STAFF");
    }

    @Test
    void renameAndAuditTrail() {
        var owner = api.registerStore(ApiClient.uniqueLogin("o"));
        var staff = api.createActiveStaff(owner, ApiClient.uniqueLogin("ren"));

        var renamed = api.put("/api/v1/users/" + staff.userId(), owner.accessToken(), Map.of("fullName", "Бакыт Т."));

        assertThat(renamed.status()).isEqualTo(200);
        assertThat(renamed.body().path("fullName").asString()).isEqualTo("Бакыт Т.");
        assertThat(jdbc.queryForList("select event_type from audit_log where store_id = ? order by id",
                String.class, owner.storeId()))
                .contains("STORE_REGISTERED", "USER_CREATED", "PASSWORD_CHANGED", "USER_UPDATED");
    }
}
