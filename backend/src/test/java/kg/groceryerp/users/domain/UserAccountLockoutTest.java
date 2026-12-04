package kg.groceryerp.users.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import kg.groceryerp.shared.security.Role;
import org.junit.jupiter.api.Test;

/** FR-003: 5 неудач за 15 минут → блокировка на 15 минут; успешный вход обнуляет счётчик. */
class UserAccountLockoutTest {

    private static final Duration WINDOW = Duration.ofMinutes(15);
    private static final Instant T0 = Instant.parse("2026-12-02T03:00:00Z");

    private UserAccount user() {
        return UserAccount.create(1, Role.STAFF, "kassir", "Кассир", "$argon2id$x", false, null, T0);
    }

    @Test
    void FR_003_fifthFailureWithinWindowLocks() {
        UserAccount user = user();
        for (int i = 0; i < 4; i++) {
            assertThat(user.registerFailedLogin(T0.plusSeconds(i * 60L), 5, WINDOW, WINDOW)).isFalse();
        }
        assertThat(user.registerFailedLogin(T0.plusSeconds(300), 5, WINDOW, WINDOW)).isTrue();
        assertThat(user.isLocked(T0.plusSeconds(301))).isTrue();
        assertThat(user.getLockedUntil()).isEqualTo(T0.plusSeconds(300).plus(WINDOW));
        assertThat(user.isLocked(T0.plusSeconds(300).plus(WINDOW))).isFalse();
    }

    @Test
    void failuresOutsideWindowStartNewSeries() {
        UserAccount user = user();
        for (int i = 0; i < 4; i++) {
            user.registerFailedLogin(T0, 5, WINDOW, WINDOW);
        }
        assertThat(user.registerFailedLogin(T0.plus(WINDOW).plusSeconds(1), 5, WINDOW, WINDOW)).isFalse();
    }

    @Test
    void successResetsCounter() {
        UserAccount user = user();
        for (int i = 0; i < 4; i++) {
            user.registerFailedLogin(T0, 5, WINDOW, WINDOW);
        }
        user.registerSuccessfulLogin(T0.plusSeconds(10));
        for (int i = 0; i < 4; i++) {
            assertThat(user.registerFailedLogin(T0.plusSeconds(20), 5, WINDOW, WINDOW)).isFalse();
        }
        assertThat(user.getLastLoginAt()).isEqualTo(T0.plusSeconds(10));
    }

    @Test
    void passwordChangeAndDeactivationBumpTokenVersion() {
        UserAccount user = user();
        int before = user.getTokenVersion();
        user.changePassword("$argon2id$y", true, T0, 7L);
        user.deactivate(T0, 7L);
        assertThat(user.getTokenVersion()).isEqualTo(before + 2);
        assertThat(user.isMustChangePassword()).isTrue();
        assertThat(user.isActive()).isFalse();
    }

    @Test
    void loginIsStoredLowercase() {
        assertThat(UserAccount.create(1, Role.OWNER, " Aigul.Shop ", "А", "$argon2id$x", false, null, T0).getLogin())
                .isEqualTo("aigul.shop");
    }
}
