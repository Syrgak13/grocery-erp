package kg.groceryerp.auth.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.net.InetAddress;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Refresh-токен (SECURITY §2.3, §2.5). В БД хранится только SHA-256 случайного значения.
 * Цепочка ({@code familyId}) — один вход: при каждом обновлении старый токен отзывается как
 * {@code ROTATED}, новый получает ту же цепочку и тот же абсолютный срок.
 */
@Entity
@Table(name = "refresh_token")
public class RefreshToken {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false)
    private Long userId;

    @Column(nullable = false, updatable = false)
    private UUID familyId;

    @Column(nullable = false, updatable = false)
    private byte[] tokenHash;

    @Column(nullable = false, updatable = false)
    private int tokenVersion;

    @Column(nullable = false, updatable = false)
    private Instant issuedAt;

    @Column(nullable = false)
    private Instant lastUsedAt;

    @Column(nullable = false, updatable = false)
    private Instant familyExpiresAt;

    private Long replacedById;
    private Instant revokedAt;

    @Enumerated(EnumType.STRING)
    private RevokeReason revokeReason;

    @Column(updatable = false)
    private String userAgent;

    @JdbcTypeCode(SqlTypes.INET)
    @Column(updatable = false)
    private InetAddress ip;

    protected RefreshToken() {
    }

    public static RefreshToken issue(long userId, int tokenVersion, UUID familyId, byte[] tokenHash,
                                     Instant now, Instant familyExpiresAt, String userAgent, InetAddress ip) {
        RefreshToken token = new RefreshToken();
        token.userId = userId;
        token.tokenVersion = tokenVersion;
        token.familyId = familyId;
        token.tokenHash = tokenHash.clone();
        token.issuedAt = now;
        token.lastUsedAt = now;
        token.familyExpiresAt = familyExpiresAt;
        token.userAgent = userAgent;
        token.ip = ip;
        return token;
    }

    /** FR-005: бездействие 8 ч или абсолютный срок 24 ч от входа. */
    public boolean isExpired(Instant now, Duration idleTimeout) {
        return !now.isBefore(familyExpiresAt) || now.isAfter(lastUsedAt.plus(idleTimeout));
    }

    public boolean isRevoked() {
        return revokedAt != null;
    }

    public void revoke(RevokeReason reason, Instant now) {
        if (revokedAt == null) {
            revokedAt = now;
            revokeReason = reason;
        }
    }

    public void replaceWith(RefreshToken next, Instant now) {
        revoke(RevokeReason.ROTATED, now);
        replacedById = next.getId();
    }

    public Long getId() {
        return id;
    }

    public long getUserId() {
        return userId;
    }

    public UUID getFamilyId() {
        return familyId;
    }

    public int getTokenVersion() {
        return tokenVersion;
    }

    public Instant getFamilyExpiresAt() {
        return familyExpiresAt;
    }

    public RevokeReason getRevokeReason() {
        return revokeReason;
    }
}
