package kg.groceryerp.shared.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;

/** SECURITY §2.3: ключи HS256 ≥ 256 бит, ротация с предыдущим ключом, проверка iss/aud/exp. */
class JwtKeysTest {

    static final String KEY_A = Base64.getEncoder().encodeToString("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa".getBytes());
    static final String KEY_B = Base64.getEncoder().encodeToString("bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb".getBytes());

    private final JwtConfig config = new JwtConfig();

    @Test
    void missingSecretFailsStartupOutsideDev() {
        assertThatThrownBy(() -> JwtKeys.from(properties(null, null, false)))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("JWT_SECRET_CURRENT");
    }

    @Test
    void shortSecretIsRejected() {
        String shortKey = Base64.getEncoder().encodeToString("too-short".getBytes());
        assertThatThrownBy(() -> JwtKeys.from(properties(shortKey, null, false)))
                .hasMessageContaining("256 bits");
    }

    @Test
    void tokenSignedWithPreviousKeyIsAcceptedDuringRotation() {
        var oldKeys = JwtKeys.from(properties(KEY_A, null, false));
        String token = config.jwtEncoder(oldKeys).encode(params("grocery-erp-api", Duration.ofMinutes(15))).getTokenValue();

        var rotated = JwtKeys.from(properties(KEY_B, KEY_A, false));
        var decoder = config.jwtDecoder(rotated, properties(KEY_B, KEY_A, false), Clock.systemUTC());
        assertThat(decoder.decode(token).getSubject()).isEqualTo("42");

        var withoutPrevious = JwtKeys.from(properties(KEY_B, null, false));
        var strictDecoder = config.jwtDecoder(withoutPrevious, properties(KEY_B, null, false), Clock.systemUTC());
        assertThatThrownBy(() -> strictDecoder.decode(token)).isInstanceOf(JwtException.class);
    }

    @Test
    void wrongAudienceAndExpiredTokensAreRejected() {
        var keys = JwtKeys.from(properties(KEY_A, null, false));
        var decoder = config.jwtDecoder(keys, properties(KEY_A, null, false), Clock.systemUTC());
        var encoder = config.jwtEncoder(keys);

        String foreignAudience = encoder.encode(params("someone-else", Duration.ofMinutes(15))).getTokenValue();
        String expired = encoder.encode(params("grocery-erp-api", Duration.ofMinutes(-1))).getTokenValue();

        assertThatThrownBy(() -> decoder.decode(foreignAudience)).isInstanceOf(JwtException.class);
        assertThatThrownBy(() -> decoder.decode(expired)).isInstanceOf(JwtException.class);
    }

    private static JwtProperties properties(String current, String previous, boolean ephemeral) {
        return new JwtProperties(current, previous, "grocery-erp", "grocery-erp-api", Duration.ofMinutes(15), ephemeral);
    }

    private static JwtEncoderParameters params(String audience, Duration ttl) {
        Instant now = Instant.now(Clock.systemUTC());
        var claims = JwtClaimsSet.builder().issuer("grocery-erp").audience(List.of(audience)).subject("42")
                .issuedAt(now.minusSeconds(120)).expiresAt(now.plus(ttl)).build();
        return JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims);
    }
}
