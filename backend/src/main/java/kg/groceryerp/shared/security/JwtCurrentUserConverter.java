package kg.groceryerp.shared.security;

import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.stereotype.Component;

/**
 * Шаги 2–4 проверки запроса (SECURITY §2.4): по {@code sub} загрузить пользователя (кэш 30 с),
 * отказать, если он отключён или {@code tv} в токене не равен {@code token_version} (FR-006),
 * и положить {@link CurrentUser} в контекст безопасности.
 */
@Component
class JwtCurrentUserConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    static final String CLAIM_STORE = "store";
    static final String CLAIM_ROLE = "role";
    static final String CLAIM_TOKEN_VERSION = "tv";

    private final PrincipalCache principals;

    JwtCurrentUserConverter(PrincipalCache principals) {
        this.principals = principals;
    }

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        long userId;
        long storeId;
        int tokenVersion;
        try {
            userId = Long.parseLong(jwt.getSubject());
            storeId = ((Number) jwt.getClaims().get(CLAIM_STORE)).longValue();
            tokenVersion = ((Number) jwt.getClaims().get(CLAIM_TOKEN_VERSION)).intValue();
        } catch (RuntimeException e) {
            throw new InvalidBearerTokenException("Malformed token claims");
        }
        PrincipalData data = principals.get(userId)
                .filter(PrincipalData::active)
                .filter(principal -> principal.tokenVersion() == tokenVersion)
                .filter(principal -> principal.storeId() == storeId)
                .orElseThrow(() -> new InvalidBearerTokenException("Session is no longer valid"));
        return new CurrentUserAuthentication(data.toCurrentUser());
    }
}
