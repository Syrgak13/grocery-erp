package kg.groceryerp.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import kg.groceryerp.support.ApiClient;
import kg.groceryerp.support.ApiIntegrationTest;
import org.junit.jupiter.api.Test;

/** AC-AUTH-02, FR-003: 5 неудач за 15 минут → блокировка на 15 минут даже для верного пароля. */
class LoginLockoutIT extends ApiIntegrationTest {

    @Test
    void AC_AUTH_02_fiveFailuresLockAccountForFifteenMinutes() {
        String login = ApiClient.uniqueLogin("lock");
        api.registerStore(login);

        for (int attempt = 1; attempt <= 4; attempt++) {
            assertThat(api.login(login, "wrong-" + attempt).code()).isEqualTo("AUTH_INVALID_CREDENTIALS");
        }
        var fifth = api.login(login, "wrong-5");
        assertThat(fifth.status()).isEqualTo(423);
        assertThat(fifth.code()).isEqualTo("AUTH_LOCKED");
        assertThat(fifth.body().path("params").path("lockedUntil").asString()).isNotBlank();

        var sixthWithCorrectPassword = api.login(login, ApiClient.STRONG_PASSWORD);
        assertThat(sixthWithCorrectPassword.status()).isEqualTo(423);
        assertThat(sixthWithCorrectPassword.code()).isEqualTo("AUTH_LOCKED");

        clock.advance(Duration.ofMinutes(15).plusSeconds(1));
        assertThat(api.login(login, ApiClient.STRONG_PASSWORD).status()).isEqualTo(200);
    }

    @Test
    void failuresSpreadOverMoreThanFifteenMinutesDoNotLock() {
        String login = ApiClient.uniqueLogin("slow");
        api.registerStore(login);

        for (int attempt = 1; attempt <= 4; attempt++) {
            api.login(login, "wrong-" + attempt);
        }
        clock.advance(Duration.ofMinutes(16));
        assertThat(api.login(login, "wrong-5").code()).isEqualTo("AUTH_INVALID_CREDENTIALS");
        assertThat(api.login(login, ApiClient.STRONG_PASSWORD).status()).isEqualTo(200);
    }

    @Test
    void successfulLoginResetsFailureCounter() {
        String login = ApiClient.uniqueLogin("reset");
        api.registerStore(login);

        for (int attempt = 1; attempt <= 4; attempt++) {
            api.login(login, "wrong-" + attempt);
        }
        assertThat(api.login(login, ApiClient.STRONG_PASSWORD).status()).isEqualTo(200);
        for (int attempt = 1; attempt <= 4; attempt++) {
            assertThat(api.login(login, "wrong-again-" + attempt).code()).isEqualTo("AUTH_INVALID_CREDENTIALS");
        }
    }
}
