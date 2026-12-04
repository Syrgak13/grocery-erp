package kg.groceryerp.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import kg.groceryerp.support.ApiClient;
import kg.groceryerp.support.ApiIntegrationTest;
import org.junit.jupiter.api.Test;

/** AC-AUTH-08, FR-002, SECURITY §2.6: выход и «выйти на всех устройствах». */
class LogoutIT extends ApiIntegrationTest {

    @Test
    void AC_AUTH_08_oldCookieIsRejectedAfterLogout() {
        var session = api.registerStore(ApiClient.uniqueLogin("logout"));

        var logout = api.send("POST", "/api/v1/auth/logout", session.accessToken(), null,
                Map.of("Cookie", "refresh_token=" + session.refreshCookie()));
        assertThat(logout.status()).isEqualTo(204);
        assertThat(logout.header("Set-Cookie")).hasValueSatisfying(cookie -> assertThat(cookie).contains("Max-Age=0"));

        assertThat(api.refresh(session.refreshCookie()).status()).isEqualTo(401);
    }

    @Test
    void logoutAllEndsEverySessionOfUser() {
        String login = ApiClient.uniqueLogin("everywhere");
        var first = api.registerStore(login);
        var second = api.loginOk(login, ApiClient.STRONG_PASSWORD);

        assertThat(api.post("/api/v1/auth/logout-all", second.accessToken(), null).status()).isEqualTo(204);

        assertThat(api.get("/api/v1/auth/me", first.accessToken()).status()).isEqualTo(401);
        assertThat(api.get("/api/v1/auth/me", second.accessToken()).status()).isEqualTo(401);
        assertThat(api.refresh(first.refreshCookie()).status()).isEqualTo(401);
        assertThat(api.refresh(second.refreshCookie()).status()).isEqualTo(401);
        assertThat(api.login(login, ApiClient.STRONG_PASSWORD).status()).isEqualTo(200);
    }
}
