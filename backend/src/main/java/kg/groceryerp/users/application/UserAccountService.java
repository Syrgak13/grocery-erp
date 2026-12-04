package kg.groceryerp.users.application;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import kg.groceryerp.shared.audit.AuditEvent;
import kg.groceryerp.shared.audit.AuditEventTypes;
import kg.groceryerp.shared.audit.AuditLog;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import kg.groceryerp.shared.security.CurrentUser;
import kg.groceryerp.shared.security.LoginProperties;
import kg.groceryerp.shared.security.Permission;
import kg.groceryerp.shared.security.PrincipalCache;
import kg.groceryerp.shared.security.PrincipalData;
import kg.groceryerp.shared.security.PrincipalSource;
import kg.groceryerp.shared.security.Role;
import kg.groceryerp.shared.time.BusinessClock;
import kg.groceryerp.shared.web.ClientRequestInfo;
import kg.groceryerp.users.api.AuthenticationResult;
import kg.groceryerp.users.api.TokenSubject;
import kg.groceryerp.users.api.UserAccounts;
import kg.groceryerp.users.api.UserProfile;
import kg.groceryerp.users.api.UserSessionsRevoked;
import kg.groceryerp.users.domain.Logins;
import kg.groceryerp.users.domain.PasswordPolicy;
import kg.groceryerp.users.domain.UserAccount;
import kg.groceryerp.users.domain.UserPermissionGrant;
import kg.groceryerp.users.persistence.UserAccountRepository;
import kg.groceryerp.users.persistence.UserPermissionRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Lazy;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Учётные записи для входа и проверки токенов (SECURITY §2.1–2.6). Реализует {@link PrincipalSource},
 * через который {@code shared} проверяет каждый запрос, не завися от модуля users.
 */
@Service
public class UserAccountService implements UserAccounts, PrincipalSource {

    private final UserAccountRepository users;
    private final UserPermissionRepository permissions;
    private final PasswordEncoder encoder;
    private final PasswordPolicy policy;
    private final LoginProperties loginProperties;
    private final AuditLog audit;
    private final BusinessClock clock;
    private final ApplicationEventPublisher events;
    private final PrincipalCache principals;
    /** Хеш случайного пароля: проверяется, когда логина нет, чтобы время ответа его не выдавало (SECURITY §2.2). */
    private final String dummyHash;

    public UserAccountService(UserAccountRepository users, UserPermissionRepository permissions,
                              PasswordEncoder encoder, PasswordPolicy policy, LoginProperties loginProperties,
                              AuditLog audit, BusinessClock clock, ApplicationEventPublisher events,
                              @Lazy PrincipalCache principals) {
        this.users = users;
        this.permissions = permissions;
        this.encoder = encoder;
        this.policy = policy;
        this.loginProperties = loginProperties;
        this.audit = audit;
        this.clock = clock;
        this.events = events;
        this.principals = principals;
        byte[] random = new byte[24];
        new SecureRandom().nextBytes(random);
        this.dummyHash = encoder.encode(Base64.getEncoder().encodeToString(random));
    }

    @Override
    @Transactional
    public TokenSubject createOwner(long storeId, String fullName, String login, String rawPassword) {
        policy.check(rawPassword, login, "password");
        UserAccount owner = insert(UserAccount.create(storeId, Role.OWNER, login, fullName,
                encoder.encode(rawPassword), false, null, clock.now()));
        return subjectOf(owner);
    }

    /** Вставка с проверкой уникальности логина в любом регистре (BR-123, AC-AUTH-06). */
    public UserAccount insert(UserAccount user) {
        if (users.existsByLogin(user.getLogin())) {
            throw BusinessException.forField(ErrorCode.USERNAME_TAKEN, "login");
        }
        try {
            return users.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {
            // Параллельная регистрация с тем же логином: уникальный индекс uq_app_user_login
            throw BusinessException.forField(ErrorCode.USERNAME_TAKEN, "login");
        }
    }

    /**
     * Вход (SECURITY §2.2, FR-003, D-054). Транзакция фиксирует счётчик неудач и запись аудита
     * даже при отказе: результат возвращается значением, а не исключением.
     */
    @Override
    @Transactional
    public AuthenticationResult authenticate(String login, String rawPassword) {
        String normalized = Logins.normalize(login);
        Optional<UserAccount> found = users.lockByLoginForAuthentication(normalized);
        if (found.isEmpty()) {
            encoder.matches(rawPassword, dummyHash);
            audit.record(AuditEvent.of(null, null, AuditEventTypes.LOGIN_FAILED)
                    .change(null, loginDetails(Map.of("login", normalized, "reason", "UNKNOWN_LOGIN"))));
            return new AuthenticationResult.InvalidCredentials();
        }
        UserAccount user = found.get();
        var now = clock.now();
        if (user.isLocked(now)) {
            audit.record(loginEvent(user, AuditEventTypes.LOGIN_FAILED, "LOCKED"));
            return new AuthenticationResult.Locked(user.getLockedUntil());
        }
        if (!encoder.matches(rawPassword, user.getPasswordHash())) {
            boolean lockedNow = user.registerFailedLogin(now, loginProperties.maxFailures(),
                    loginProperties.failureWindow(), loginProperties.lockDuration());
            audit.record(loginEvent(user, AuditEventTypes.LOGIN_FAILED, "BAD_PASSWORD"));
            if (lockedNow) {
                audit.record(loginEvent(user, AuditEventTypes.LOGIN_LOCKED, null));
                return new AuthenticationResult.Locked(user.getLockedUntil());
            }
            return new AuthenticationResult.InvalidCredentials();
        }
        // D-054: «учётная запись отключена» сообщается только при верном пароле
        if (!user.isActive()) {
            audit.record(loginEvent(user, AuditEventTypes.LOGIN_FAILED, "INACTIVE"));
            return new AuthenticationResult.Inactive();
        }
        user.registerSuccessfulLogin(now);
        audit.record(loginEvent(user, AuditEventTypes.LOGIN_SUCCESS, null));
        return new AuthenticationResult.Success(subjectOf(user));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<TokenSubject> tokenSubject(long userId) {
        return users.findForAuthentication(userId).map(UserAccountService::subjectOf);
    }

    @Override
    @Transactional(readOnly = true)
    public UserProfile profile(long storeId, long userId) {
        UserAccount user = users.findInStore(storeId, userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        return new UserProfile(user.getId(), user.getStoreId(), user.getLogin(), user.getFullName(), user.getRole(),
                permissionsOf(user), user.isMustChangePassword());
    }

    @Override
    @Transactional
    public TokenSubject changePassword(CurrentUser current, String currentPassword, String newPassword) {
        UserAccount user = users.findInStore(current.storeId(), current.userId())
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        if (!encoder.matches(currentPassword, user.getPasswordHash())) {
            throw BusinessException.forField(ErrorCode.PASSWORD_CURRENT_INVALID, "currentPassword");
        }
        policy.check(newPassword, user.getLogin(), "newPassword");
        if (newPassword.equals(currentPassword)) {
            throw BusinessException.forField(ErrorCode.PASSWORD_SAME_AS_CURRENT, "newPassword");
        }
        user.changePassword(encoder.encode(newPassword), false, clock.now(), user.getId());
        users.saveAndFlush(user);
        audit.record(AuditEvent.of(user.getStoreId(), user.getId(), AuditEventTypes.PASSWORD_CHANGED)
                .entity("user", user.getId()));
        sessionsRevoked(user);
        return subjectOf(user);
    }

    @Override
    @Transactional
    public void revokeAllSessions(CurrentUser current) {
        UserAccount user = users.findInStore(current.storeId(), current.userId())
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        user.revokeSessions(clock.now(), user.getId());
        users.saveAndFlush(user);
        audit.record(AuditEvent.of(user.getStoreId(), user.getId(), AuditEventTypes.LOGOUT_ALL).entity("user", user.getId()));
        sessionsRevoked(user);
    }

    /** Шаг 2 проверки запроса (SECURITY §2.4). */
    @Override
    @Transactional(readOnly = true)
    public Optional<PrincipalData> load(long userId) {
        return users.findForAuthentication(userId).map(user -> new PrincipalData(user.getId(), user.getStoreId(),
                user.getRole(), user.isActive(), user.getTokenVersion(), user.isMustChangePassword(),
                permissionsOf(user)));
    }

    /** Сброс кэша проверки запросов и отзыв refresh-цепочек в модуле auth (FR-006). */
    public void sessionsRevoked(UserAccount user) {
        principals.evict(user.getId());
        events.publishEvent(new UserSessionsRevoked(user.getId()));
    }

    public Set<Permission> permissionsOf(UserAccount user) {
        if (user.getRole() == Role.OWNER) {
            return EnumSet.allOf(Permission.class);
        }
        return permissions.findForUser(user.getStoreId(), user.getId()).stream()
                .map(UserPermissionGrant::getPermission)
                .map(Permission::fromCode)
                .collect(Collectors.toCollection(() -> EnumSet.noneOf(Permission.class)));
    }

    static TokenSubject subjectOf(UserAccount user) {
        return new TokenSubject(user.getId(), user.getStoreId(), user.getRole(), user.getTokenVersion(), user.isActive());
    }

    private static AuditEvent loginEvent(UserAccount user, String type, String reason) {
        Map<String, Object> details = new LinkedHashMap<>();
        if (reason != null) {
            details.put("reason", reason);
        }
        return AuditEvent.of(user.getStoreId(), user.getId(), type).entity("user", user.getId())
                .change(null, loginDetails(details));
    }

    /** IP пишется в колонку {@code ip}; User-Agent — в {@code new_value} (SECURITY §2.2, п. 6). */
    private static Map<String, Object> loginDetails(Map<String, Object> details) {
        Map<String, Object> result = new LinkedHashMap<>(details);
        String userAgent = ClientRequestInfo.userAgent();
        if (userAgent != null) {
            result.put("userAgent", userAgent);
        }
        return result;
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public java.util.Map<Long, String> fullNames(long storeId, java.util.Collection<Long> userIds) {
        java.util.Map<Long, String> names = new java.util.HashMap<>();
        if (userIds.isEmpty()) {
            return names;
        }
        java.util.Set<Long> wanted = new java.util.HashSet<>(userIds);
        users.listInStore(storeId).stream().filter(u -> wanted.contains(u.getId()))
                .forEach(u -> names.put(u.getId(), u.getFullName()));
        return names;
    }
}
