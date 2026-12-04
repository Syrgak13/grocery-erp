package kg.groceryerp.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.Map;
import kg.groceryerp.support.ApiClient;
import kg.groceryerp.support.ApiIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/** AC-AUTH-05, FR-005, SECURITY §2.5, §5: ротация refresh, сроки, повторное использование, CSRF. */
class RefreshTokenIT extends ApiIntegrationTest {

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void refreshRotatesTokenAndIssuesNewAccessToken() {
        var session = api.registerStore(ApiClient.uniqueLogin("rot"));

        var refreshed = api.refresh(session.refreshCookie());

        assertThat(refreshed.status()).isEqualTo(200);
        assertThat(refreshed.body().path("accessToken").asString()).isNotEqualTo(session.accessToken());
        assertThat(refreshed.refreshCookie()).hasValueSatisfying(cookie ->
                assertThat(cookie).isNotEqualTo(session.refreshCookie()).hasSize(43));
        String newAccess = refreshed.body().path("accessToken").asString();
        assertThat(api.get("/api/v1/auth/me", newAccess).status()).isEqualTo(200);
    }

    @Test
    void AC_AUTH_05_idleForEightHoursEndsSession() {
        var session = api.registerStore(ApiClient.uniqueLogin("idle"));

        clock.advance(Duration.ofHours(8).plusMinutes(1));
        var response = api.refresh(session.refreshCookie());

        assertThat(response.status()).isEqualTo(401);
        assertThat(response.code()).isEqualTo("AUTH_REFRESH_INVALID");
        // Браузер должен забыть недействительную cookie
        assertThat(response.header("Set-Cookie")).hasValueSatisfying(cookie -> assertThat(cookie).contains("Max-Age=0"));
        // Access-токен (15 мин) к этому времени тоже истёк
        assertThat(api.get("/api/v1/auth/me", session.accessToken()).status()).isEqualTo(401);
    }

    @Test
    void AC_AUTH_05_absoluteLifetimeIsTwentyFourHoursEvenWithActivity() {
        var session = api.registerStore(ApiClient.uniqueLogin("abs"));
        String cookie = session.refreshCookie();

        for (int hours = 7; hours < 24; hours += 7) {
            clock.advance(Duration.ofHours(7));
            var refreshed = api.refresh(cookie);
            assertThat(refreshed.status()).as("refresh after %d h", hours).isEqualTo(200);
            cookie = refreshed.refreshCookie().orElseThrow();
        }
        clock.advance(Duration.ofHours(4)); // 25 ч от входа
        assertThat(api.refresh(cookie).status()).isEqualTo(401);
    }

    @Test
    void reuseOfRotatedTokenRevokesFamily() {
        var session = api.registerStore(ApiClient.uniqueLogin("reuse"));
        var rotated = api.refresh(session.refreshCookie());
        String fresh = rotated.refreshCookie().orElseThrow();

        // Злоумышленник предъявляет украденный старый токен
        var replay = api.refresh(session.refreshCookie());
        assertThat(replay.status()).isEqualTo(401);
        assertThat(replay.code()).isEqualTo("AUTH_REFRESH_REUSED");

        // Вся цепочка отозвана: и новый токен законного пользователя больше не работает
        assertThat(api.refresh(fresh).status()).isEqualTo(401);
        assertThat(jdbc.queryForObject(
                "select count(*) from audit_log where user_id = ? and event_type = 'AUTH_REFRESH_REUSED'",
                Long.class, session.userId())).isEqualTo(1L);
    }

    @Test
    void refreshWithoutCsrfHeaderIsRejected() {
        var session = api.registerStore(ApiClient.uniqueLogin("csrf"));
        var response = api.send("POST", "/api/v1/auth/refresh", null, null,
                Map.of("Cookie", "refresh_token=" + session.refreshCookie()));
        assertThat(response.status()).isEqualTo(403);
        assertThat(response.code()).isEqualTo("CSRF_REJECTED");
    }

    @Test
    void refreshFromForeignOriginIsRejected() {
        var session = api.registerStore(ApiClient.uniqueLogin("origin"));
        var response = api.send("POST", "/api/v1/auth/refresh", null, null, Map.of(
                "Cookie", "refresh_token=" + session.refreshCookie(),
                "X-Requested-With", "grocery-erp",
                "Origin", "https://evil.example"));
        assertThat(response.status()).isEqualTo(403);
        assertThat(response.code()).isEqualTo("CSRF_REJECTED");
    }

    @Test
    void refreshFromSameOriginIsAccepted() {
        var session = api.registerStore(ApiClient.uniqueLogin("same"));
        var response = api.send("POST", "/api/v1/auth/refresh", null, null, Map.of(
                "Cookie", "refresh_token=" + session.refreshCookie(),
                "X-Requested-With", "grocery-erp",
                "Origin", "http://localhost:" + port));
        assertThat(response.status()).isEqualTo(200);
    }

    @Test
    void garbageCookieIsInvalid() {
        assertThat(api.refresh("not-a-token").code()).isEqualTo("AUTH_REFRESH_INVALID");
        assertThat(api.send("POST", "/api/v1/auth/refresh", null, null,
                Map.of("X-Requested-With", "grocery-erp")).status()).isEqualTo(401);
    }

    @Test
    void onlyHashOfRefreshTokenIsStored() {
        var session = api.registerStore(ApiClient.uniqueLogin("hashrt"));
        Long plain = jdbc.queryForObject("select count(*) from refresh_token where encode(token_hash, 'escape') like ?",
                Long.class, "%" + session.refreshCookie() + "%");
        assertThat(plain).isZero();
        assertThat(jdbc.queryForObject("select count(*) from refresh_token where user_id = ?", Long.class,
                session.userId())).isEqualTo(1L);
    }
}
