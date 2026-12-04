package kg.groceryerp.auth.application;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import kg.groceryerp.auth.domain.RefreshToken;
import kg.groceryerp.auth.domain.RefreshTokenValues;
import kg.groceryerp.auth.domain.RevokeReason;
import kg.groceryerp.auth.persistence.RefreshTokenRepository;
import kg.groceryerp.shared.audit.AuditEvent;
import kg.groceryerp.shared.audit.AuditEventTypes;
import kg.groceryerp.shared.audit.AuditLog;
import kg.groceryerp.shared.time.BusinessClock;
import kg.groceryerp.shared.web.ClientRequestInfo;
import kg.groceryerp.users.api.TokenSubject;
import kg.groceryerp.users.api.UserAccounts;
import kg.groceryerp.users.api.UserSessionsRevoked;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Цепочки refresh-токенов (SECURITY §2.5, §2.6): выдача при входе, ротация с обнаружением
 * повторного использования, отзыв при выходе и при изменении пользователя.
 */
@Service
public class RefreshSessions {

    private final RefreshTokenRepository tokens;
    private final UserAccounts users;
    private final AuthProperties properties;
    private final AuditLog audit;
    private final BusinessClock clock;

    public RefreshSessions(RefreshTokenRepository tokens, UserAccounts users, AuthProperties properties,
                           AuditLog audit, BusinessClock clock) {
        this.tokens = tokens;
        this.users = users;
        this.properties = properties;
        this.audit = audit;
        this.clock = clock;
    }

    /** Новая цепочка — новый вход; абсолютный срок 24 ч отсчитывается отсюда (FR-005). */
    @Transactional(propagation = Propagation.MANDATORY)
    public IssuedRefresh start(TokenSubject subject) {
        Instant now = clock.now();
        return issue(subject, UUID.randomUUID(), now, now.plus(properties.absoluteTimeout())).issued();
    }

    /**
     * Ротация (SECURITY §2.5). Результат — значение, а не исключение: отзыв цепочки и запись
     * {@code AUTH_REFRESH_REUSED} в аудит должны зафиксироваться, хотя клиент получит 401.
     */
    @Transactional
    public Rotation rotate(String rawToken) {
        if (!RefreshTokenValues.looksValid(rawToken)) {
            return new Rotation.Invalid();
        }
        Optional<RefreshToken> found = tokens.lockByHash(RefreshTokenValues.hash(rawToken));
        if (found.isEmpty()) {
            return new Rotation.Invalid();
        }
        RefreshToken current = found.get();
        Instant now = clock.now();
        if (current.isRevoked()) {
            if (current.getRevokeReason() == RevokeReason.ROTATED) {
                tokens.revokeFamily(current.getFamilyId(), RevokeReason.REUSE_DETECTED, now);
                Optional<TokenSubject> owner = users.tokenSubject(current.getUserId());
                audit.record(AuditEvent.of(owner.map(TokenSubject::storeId).orElse(null), current.getUserId(),
                        AuditEventTypes.AUTH_REFRESH_REUSED).entity("refresh_family", null)
                        .change(null, Map.of("familyId", current.getFamilyId().toString())));
                return new Rotation.Reused();
            }
            return new Rotation.Invalid();
        }
        if (current.isExpired(now, properties.idleTimeout())) {
            return new Rotation.Invalid();
        }
        Optional<TokenSubject> subject = users.tokenSubject(current.getUserId())
                .filter(TokenSubject::active)
                .filter(user -> user.tokenVersion() == current.getTokenVersion());
        if (subject.isEmpty()) {
            current.revoke(RevokeReason.USER_CHANGED, now);
            return new Rotation.Invalid();
        }
        Created next = issue(subject.get(), current.getFamilyId(), now, current.getFamilyExpiresAt());
        current.replaceWith(next.entity(), now);
        return new Rotation.Rotated(subject.get(), next.issued());
    }

    /** Выход (FR-002): отзыв цепочки текущего браузера; чужой токен не трогаем. */
    @Transactional
    public void endSession(String rawToken, long userId) {
        if (!RefreshTokenValues.looksValid(rawToken)) {
            return;
        }
        tokens.lockByHash(RefreshTokenValues.hash(rawToken))
                .filter(token -> token.getUserId() == userId)
                .ifPresent(token -> tokens.revokeFamily(token.getFamilyId(), RevokeReason.LOGOUT, clock.now()));
    }

    /** FR-006: деактивация, смена/сброс пароля, «выйти везде» — отзыв всех цепочек пользователя. */
    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void onSessionsRevoked(UserSessionsRevoked event) {
        tokens.revokeAllForUser(event.userId(), RevokeReason.USER_CHANGED, clock.now());
    }

    private Created issue(TokenSubject subject, UUID family, Instant now, Instant familyExpiresAt) {
        String raw = RefreshTokenValues.newToken();
        RefreshToken entity = tokens.saveAndFlush(RefreshToken.issue(subject.userId(), subject.tokenVersion(), family,
                RefreshTokenValues.hash(raw), now, familyExpiresAt, ClientRequestInfo.userAgent(), clientIp()));
        return new Created(entity, new IssuedRefresh(raw, familyExpiresAt));
    }

    private static InetAddress clientIp() {
        String ip = ClientRequestInfo.ip();
        if (ip == null) {
            return null;
        }
        try {
            return InetAddress.getByName(ip);
        } catch (UnknownHostException e) {
            return null;
        }
    }

    private record Created(RefreshToken entity, IssuedRefresh issued) {
    }

    /** Значение для cookie и момент, когда цепочка истекает в любом случае. */
    public record IssuedRefresh(String token, Instant expiresAt) {
    }

    public sealed interface Rotation {
        record Rotated(TokenSubject subject, IssuedRefresh refresh) implements Rotation {
        }

        record Invalid() implements Rotation {
        }

        record Reused() implements Rotation {
        }
    }
}
