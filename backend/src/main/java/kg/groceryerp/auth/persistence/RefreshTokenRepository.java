package kg.groceryerp.auth.persistence;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import kg.groceryerp.auth.domain.RefreshToken;
import kg.groceryerp.auth.domain.RevokeReason;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * Refresh-токены — техническая таблица аутентификации без {@code store_id}: токен принадлежит
 * пользователю, а магазин определяется по пользователю. Поиск — только по хешу или по пользователю.
 */
public interface RefreshTokenRepository extends Repository<RefreshToken, Long> {

    RefreshToken save(RefreshToken token);

    RefreshToken saveAndFlush(RefreshToken token);

    /** Блокировка строки: два одновременных refresh одним токеном не выпустят две цепочки. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from RefreshToken t where t.tokenHash = :hash")
    Optional<RefreshToken> lockByHash(@Param("hash") byte[] hash);

    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query("""
            update RefreshToken t set t.revokedAt = :now, t.revokeReason = :reason
            where t.familyId = :familyId and t.revokedAt is null""")
    int revokeFamily(@Param("familyId") UUID familyId, @Param("reason") RevokeReason reason, @Param("now") Instant now);

    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query("""
            update RefreshToken t set t.revokedAt = :now, t.revokeReason = :reason
            where t.userId = :userId and t.revokedAt is null""")
    int revokeAllForUser(@Param("userId") long userId, @Param("reason") RevokeReason reason, @Param("now") Instant now);
}
