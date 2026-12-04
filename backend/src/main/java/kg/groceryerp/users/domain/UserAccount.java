package kg.groceryerp.users.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Duration;
import java.time.Instant;
import kg.groceryerp.shared.security.Role;

/**
 * Учётная запись (DATABASE §3.2, таблица {@code app_user}). Физически не удаляется (FR-014).
 * {@code tokenVersion} увеличивается при любом событии, которое должно завершить сеансы (FR-006):
 * старые access-токены перестают проходить проверку на следующем же запросе.
 */
@Entity
@Table(name = "app_user")
public class UserAccount {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false)
    private Long storeId;

    @Column(nullable = false, updatable = false)
    private String login;

    @Column(nullable = false)
    private String fullName;

    @Column(nullable = false)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private Role role;

    private boolean active;
    private int tokenVersion;
    private boolean mustChangePassword;
    private short failedLoginCount;
    private Instant failureWindowStartedAt;
    private Instant lockedUntil;
    private Instant lastLoginAt;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;
    @Column(updatable = false)
    private Long createdBy;
    @Column(nullable = false)
    private Instant updatedAt;
    private Long updatedBy;

    @Version
    private long version;

    protected UserAccount() {
    }

    public static UserAccount create(long storeId, Role role, String login, String fullName, String passwordHash,
                                     boolean temporaryPassword, Long createdBy, Instant now) {
        UserAccount user = new UserAccount();
        user.storeId = storeId;
        user.role = role;
        user.login = Logins.normalize(login);
        user.fullName = fullName.strip();
        user.passwordHash = passwordHash;
        user.active = true;
        user.mustChangePassword = temporaryPassword;
        user.createdAt = now;
        user.createdBy = createdBy;
        user.touch(now, createdBy);
        return user;
    }

    /** Заблокирован ли вход сейчас (FR-003). */
    public boolean isLocked(Instant now) {
        return lockedUntil != null && now.isBefore(lockedUntil);
    }

    /**
     * Учесть неудачный вход. Серия начинается с первой неудачи; если она старше окна — начинается заново.
     *
     * @return {@code true}, если эта неудача заблокировала вход
     */
    public boolean registerFailedLogin(Instant now, int maxFailures, Duration window, Duration lockDuration) {
        if (failureWindowStartedAt == null || now.isAfter(failureWindowStartedAt.plus(window))) {
            failureWindowStartedAt = now;
            failedLoginCount = 0;
        }
        failedLoginCount++;
        if (failedLoginCount >= maxFailures) {
            lockedUntil = now.plus(lockDuration);
            failedLoginCount = 0;
            failureWindowStartedAt = null;
            return true;
        }
        return false;
    }

    /** Успешный вход обнуляет счётчик неудач (SECURITY §2.2). */
    public void registerSuccessfulLogin(Instant now) {
        failedLoginCount = 0;
        failureWindowStartedAt = null;
        lockedUntil = null;
        lastLoginAt = now;
    }

    /** Новый пароль: сеансы завершаются, временный пароль требует смены при входе (FR-006, FR-008). */
    public void changePassword(String newHash, boolean temporary, Instant now, Long changedBy) {
        passwordHash = newHash;
        mustChangePassword = temporary;
        lockedUntil = null;
        failedLoginCount = 0;
        failureWindowStartedAt = null;
        revokeSessions(now, changedBy);
    }

    public void revokeSessions(Instant now, Long changedBy) {
        tokenVersion++;
        touch(now, changedBy);
    }

    public void deactivate(Instant now, Long changedBy) {
        active = false;
        revokeSessions(now, changedBy);
    }

    public void activate(Instant now, Long changedBy) {
        active = true;
        touch(now, changedBy);
    }

    public void rename(String newFullName, Instant now, Long changedBy) {
        fullName = newFullName.strip();
        touch(now, changedBy);
    }

    private void touch(Instant now, Long userId) {
        updatedAt = now;
        updatedBy = userId;
    }

    public Long getId() {
        return id;
    }

    public long getStoreId() {
        return storeId;
    }

    public String getLogin() {
        return login;
    }

    public String getFullName() {
        return fullName;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public Role getRole() {
        return role;
    }

    public boolean isActive() {
        return active;
    }

    public int getTokenVersion() {
        return tokenVersion;
    }

    public boolean isMustChangePassword() {
        return mustChangePassword;
    }

    public Instant getLockedUntil() {
        return lockedUntil;
    }

    public Instant getLastLoginAt() {
        return lastLoginAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
