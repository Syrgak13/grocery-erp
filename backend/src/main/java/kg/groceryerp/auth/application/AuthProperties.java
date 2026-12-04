package kg.groceryerp.auth.application;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Сроки refresh-токена (FR-005) и защита маршрута refresh от CSRF (SECURITY §5).
 *
 * @param allowedOrigins дополнительные разрешённые {@code Origin} (например, {@code https://shop.kg});
 *                       запрос из того же источника, что и заголовок {@code Host}, разрешён всегда
 */
@ConfigurationProperties("grocery.security.refresh")
public record AuthProperties(
        @DefaultValue("8h") Duration idleTimeout,
        @DefaultValue("24h") Duration absoluteTimeout,
        @DefaultValue List<String> allowedOrigins) {
}
