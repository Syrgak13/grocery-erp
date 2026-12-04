package kg.groceryerp.shared.idempotency;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.util.Arrays;
import java.util.Optional;
import java.util.UUID;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import kg.groceryerp.shared.time.BusinessClock;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Идемпотентность проведения документов (BR-050–BR-054, ALGORITHMS §8). Ключ вставляется в той же
 * транзакции, что и документ: второй запрос с тем же ключом ждёт на уникальном индексе, пока первый
 * не завершится. Зафиксирован — видим его документ; откатился — строки нет, и запрос выполняется заново.
 */
@Service
public class IdempotencyService {

    public record Replay(String documentType, long documentId) {
    }

    private final JdbcTemplate jdbc;
    private final BusinessClock clock;

    public IdempotencyService(JdbcTemplate jdbc, BusinessClock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    public static UUID parseKey(String header) {
        if (header == null || header.isBlank()) {
            throw new BusinessException(ErrorCode.IDEMPOTENCY_KEY_REQUIRED);
        }
        try {
            return UUID.fromString(header.strip());
        } catch (IllegalArgumentException e) {
            throw new BusinessException(ErrorCode.IDEMPOTENCY_KEY_REQUIRED);
        }
    }

    /** SHA-256 канонического описания запроса (ALGORITHMS §8.2). */
    public static byte[] hash(String canonicalRequest) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(canonicalRequest.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Регистрирует ключ для документа. Пусто — первый запрос, документ нужно провести; иначе — повтор,
     * вернуть прежний документ. Вызывать внутри транзакции проведения, до блокировок остатков.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<Replay> register(long storeId, UUID key, String operation, byte[] requestHash, String documentType,
                                     long documentId, long userId) {
        int inserted;
        try {
            jdbc.execute("SET LOCAL lock_timeout = '3s'");
            inserted = jdbc.update("""
                    INSERT INTO idempotency_key (store_id, key, operation, request_hash, document_type, document_id,
                                                 created_by, created_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    ON CONFLICT (store_id, key) DO NOTHING""",
                    storeId, key, operation, requestHash, documentType, documentId, userId,
                    Timestamp.from(clock.now()));
        } catch (DataAccessException e) {
            if (isLockTimeout(e)) {
                throw new BusinessException(ErrorCode.REQUEST_IN_PROGRESS);
            }
            throw e;
        }
        if (inserted == 1) {
            return Optional.empty();
        }
        var existing = jdbc.queryForMap(
                "SELECT operation, request_hash, document_type, document_id FROM idempotency_key WHERE store_id = ? AND key = ?",
                storeId, key);
        if (!operation.equals(existing.get("operation"))
                || !Arrays.equals(requestHash, (byte[]) existing.get("request_hash"))) {
            throw new BusinessException(ErrorCode.IDEMPOTENCY_CONFLICT);
        }
        return Optional.of(new Replay((String) existing.get("document_type"), ((Number) existing.get("document_id")).longValue()));
    }

    static boolean isLockTimeout(Throwable error) {
        for (Throwable t = error; t != null; t = t.getCause()) {
            if (t instanceof java.sql.SQLException sql && "55P03".equals(sql.getSQLState())) {
                return true;
            }
        }
        return false;
    }
}
