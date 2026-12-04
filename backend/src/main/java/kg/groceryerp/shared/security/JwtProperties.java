package kg.groceryerp.shared.security;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Параметры access-токенов (SECURITY §2.3). Секреты приходят из окружения:
 * {@code JWT_SECRET_CURRENT} и при ротации {@code JWT_SECRET_PREVIOUS} — base64, не меньше 256 бит.
 *
 * @param allowEphemeralKey только для профилей dev и тестов: если секрет не задан, создать случайный
 *                          ключ при старте (токены не переживут перезапуск). В prod — запрещено.
 */
@ConfigurationProperties("grocery.security.jwt")
public record JwtProperties(
        String currentSecret,
        String previousSecret,
        @DefaultValue("grocery-erp") String issuer,
        @DefaultValue("grocery-erp-api") String audience,
        @DefaultValue("15m") Duration accessTokenTtl,
        @DefaultValue("false") boolean allowEphemeralKey) {
}
