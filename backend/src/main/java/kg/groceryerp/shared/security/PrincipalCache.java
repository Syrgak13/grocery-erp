package kg.groceryerp.shared.security;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.time.Duration;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Кэш состояния пользователей для проверки запросов (SECURITY §2.4): TTL 30 с как страховка,
 * а при любом изменении пользователя запись сбрасывается сразу (BR-212: права действуют ≤ 60 с).
 * Экземпляр backend один (ADR-0004), поэтому локального кэша достаточно.
 */
@Component
public class PrincipalCache {

    static final Duration TTL = Duration.ofSeconds(30);

    private final PrincipalSource source;
    private final Cache<Long, PrincipalData> cache = Caffeine.newBuilder()
            .expireAfterWrite(TTL)
            .maximumSize(10_000)
            .build();

    public PrincipalCache(PrincipalSource source) {
        this.source = source;
    }

    public Optional<PrincipalData> get(long userId) {
        PrincipalData cached = cache.getIfPresent(userId);
        if (cached != null) {
            return Optional.of(cached);
        }
        Optional<PrincipalData> loaded = source.load(userId);
        loaded.ifPresent(data -> cache.put(userId, data));
        return loaded;
    }

    /**
     * Сбросить запись сейчас и ещё раз после фиксации транзакции: иначе параллельный запрос
     * мог бы между этими моментами снова закэшировать старое состояние.
     */
    public void evict(long userId) {
        cache.invalidate(userId);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    cache.invalidate(userId);
                }
            });
        }
    }
}
