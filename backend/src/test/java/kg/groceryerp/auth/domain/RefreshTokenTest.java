package kg.groceryerp.auth.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** FR-005: refresh истекает после 8 ч бездействия или через 24 ч после входа. */
class RefreshTokenTest {

    private static final Instant LOGIN = Instant.parse("2026-12-02T02:00:00Z");
    private static final Duration IDLE = Duration.ofHours(8);

    private RefreshToken token() {
        return RefreshToken.issue(1, 0, UUID.randomUUID(), RefreshTokenValues.hash("x"), LOGIN,
                LOGIN.plus(Duration.ofHours(24)), null, null);
    }

    @Test
    void FR_005_idleAndAbsoluteLimits() {
        RefreshToken token = token();
        assertThat(token.isExpired(LOGIN.plus(Duration.ofHours(7)), IDLE)).isFalse();
        assertThat(token.isExpired(LOGIN.plus(Duration.ofHours(8)).plusSeconds(1), IDLE)).isTrue();
        assertThat(token.isExpired(LOGIN.plus(Duration.ofHours(24)), IDLE)).isTrue();
    }

    @Test
    void tokenValuesAre256BitBase64UrlAndHashed() {
        String value = RefreshTokenValues.newToken();
        assertThat(value).hasSize(43);
        assertThat(RefreshTokenValues.looksValid(value)).isTrue();
        assertThat(RefreshTokenValues.looksValid("short")).isFalse();
        assertThat(RefreshTokenValues.looksValid(value.substring(1) + "!")).isFalse();
        assertThat(RefreshTokenValues.hash(value)).hasSize(32);
    }

    @Test
    void revokeKeepsFirstReason() {
        RefreshToken token = token();
        token.revoke(RevokeReason.ROTATED, LOGIN);
        token.revoke(RevokeReason.LOGOUT, LOGIN.plusSeconds(5));
        assertThat(token.getRevokeReason()).isEqualTo(RevokeReason.ROTATED);
    }
}
