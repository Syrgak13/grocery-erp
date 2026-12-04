package kg.groceryerp.auth.application;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import java.time.Duration;
import java.util.Map;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import kg.groceryerp.shared.security.LoginProperties;
import org.springframework.stereotype.Component;

/**
 * Лимит попыток входа с одного IP (SEC-008, SECURITY §7): дублирует {@code limit_req} Nginx на случай,
 * если запрос пришёл в обход прокси. Корзины живут в памяти (один экземпляр backend, ADR-0004)
 * и удаляются через 10 минут без запросов.
 */
@Component
public class LoginRateLimiter {

    private final Cache<String, Bucket> buckets = Caffeine.newBuilder()
            .expireAfterAccess(Duration.ofMinutes(10))
            .maximumSize(100_000)
            .build();
    private final int perMinute;

    public LoginRateLimiter(LoginProperties properties) {
        this.perMinute = properties.rateLimitPerMinute();
    }

    public void check(String clientKey) {
        Bucket bucket = buckets.get(clientKey == null ? "unknown" : clientKey, key -> Bucket.builder()
                .addLimit(Bandwidth.builder().capacity(perMinute).refillGreedy(perMinute, Duration.ofMinutes(1)).build())
                .build());
        ConsumptionProbe probe = bucket.tryConsumeAndReturnRemaining(1);
        if (!probe.isConsumed()) {
            long seconds = Math.max(1, Duration.ofNanos(probe.getNanosToWaitForRefill()).toSeconds() + 1);
            throw new BusinessException(ErrorCode.RATE_LIMITED, Map.of("retryAfterSeconds", seconds));
        }
    }
}
