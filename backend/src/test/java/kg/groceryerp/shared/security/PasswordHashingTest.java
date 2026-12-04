package kg.groceryerp.shared.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** NFR-031, SECURITY §2.1: Argon2id с параметрами OWASP, хеш в формате PHC. */
class PasswordHashingTest {

    private final org.springframework.security.crypto.password.PasswordEncoder encoder =
            new PasswordHashingConfig().passwordEncoder();

    @Test
    void NFR_031_hashIsArgon2idWithOwaspParameters() {
        String hash = encoder.encode("Kassa-Tokmok-2026");

        assertThat(hash).startsWith("$argon2id$v=19$m=19456,t=2,p=1$");
        assertThat(hash).doesNotContain("Kassa-Tokmok-2026");
        assertThat(encoder.matches("Kassa-Tokmok-2026", hash)).isTrue();
        assertThat(encoder.matches("kassa-tokmok-2026", hash)).isFalse();
    }

    @Test
    void samePasswordGivesDifferentHashesBecauseOfSalt() {
        assertThat(encoder.encode("Kassa-Tokmok-2026")).isNotEqualTo(encoder.encode("Kassa-Tokmok-2026"));
    }
}
