package kg.groceryerp.shared.security;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Защита входа (FR-003, SEC-008): 5 неудач за 15 минут → блокировка на 15 минут;
 * не больше 10 попыток входа в минуту с одного IP.
 */
@ConfigurationProperties("grocery.security.login")
public record LoginProperties(
        @DefaultValue("5") int maxFailures,
        @DefaultValue("15m") Duration failureWindow,
        @DefaultValue("15m") Duration lockDuration,
        @DefaultValue("10") int rateLimitPerMinute) {
}
