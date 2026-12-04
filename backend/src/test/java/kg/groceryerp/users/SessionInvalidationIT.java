package kg.groceryerp.users;

import static org.assertj.core.api.Assertions.assertThat;

import kg.groceryerp.support.ApiClient;
import kg.groceryerp.support.ApiIntegrationTest;
import org.junit.jupiter.api.Test;

/** AC-AUTH-04, FR-006: деактивация и сброс пароля завершают сеансы сразу (кэш сбрасывается). */
class SessionInvalidationIT extends ApiIntegrationTest {

    @Test
    void AC_AUTH_04_deactivationEndsSessionOnNextRequest() {
        var owner = api.registerStore(ApiClient.uniqueLogin("o"));
        var staff = api.createActiveStaff(owner, ApiClient.uniqueLogin("deact"));
        assertThat(api.get("/api/v1/auth/me", staff.accessToken()).status()).isEqualTo(200);

        api.post("/api/v1/users/" + staff.userId() + "/deactivate", owner.accessToken(), null);

        assertThat(api.get("/api/v1/auth/me", staff.accessToken()).status()).isEqualTo(401);
        assertThat(api.refresh(staff.refreshCookie()).status()).isEqualTo(401);
    }

    @Test
    void AC_AUTH_04_passwordResetEndsSessionOnNextRequest() {
        var owner = api.registerStore(ApiClient.uniqueLogin("o"));
        var staff = api.createActiveStaff(owner, ApiClient.uniqueLogin("reset"));
        assertThat(api.get("/api/v1/store", staff.accessToken()).status()).isEqualTo(200);

        api.post("/api/v1/users/" + staff.userId() + "/reset-password", owner.accessToken(), null);

        assertThat(api.get("/api/v1/store", staff.accessToken()).status()).isEqualTo(401);
        assertThat(api.refresh(staff.refreshCookie()).status()).isEqualTo(401);
    }
}
