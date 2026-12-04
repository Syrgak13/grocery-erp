package kg.groceryerp.auth.application;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import kg.groceryerp.shared.security.JwtProperties;
import kg.groceryerp.shared.time.BusinessClock;
import kg.groceryerp.users.api.TokenSubject;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Component;

/**
 * Access JWT (SECURITY §2.3): {@code iss}, {@code aud}, {@code sub = userId}, {@code store}, {@code role},
 * {@code tv = token_version}, {@code jti}, {@code iat}, {@code exp} (15 минут). Прав в токене нет (BR-212).
 */
@Component
public class AccessTokenIssuer {

    private final JwtEncoder encoder;
    private final JwtProperties properties;
    private final BusinessClock clock;

    public AccessTokenIssuer(JwtEncoder encoder, JwtProperties properties, BusinessClock clock) {
        this.encoder = encoder;
        this.properties = properties;
        this.clock = clock;
    }

    public AccessToken issue(TokenSubject subject) {
        Instant now = clock.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(properties.issuer())
                .audience(List.of(properties.audience()))
                .subject(Long.toString(subject.userId()))
                .claim("store", subject.storeId())
                .claim("role", subject.role().name())
                .claim("tv", subject.tokenVersion())
                .id(UUID.randomUUID().toString())
                .issuedAt(now)
                .expiresAt(now.plus(properties.accessTokenTtl()))
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        String token = encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        return new AccessToken(token, properties.accessTokenTtl().toSeconds());
    }

    public record AccessToken(String value, long expiresInSeconds) {
    }
}
