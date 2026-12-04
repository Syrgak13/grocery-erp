package kg.groceryerp.auth.application;

import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import kg.groceryerp.shared.audit.AuditEvent;
import kg.groceryerp.shared.audit.AuditEventTypes;
import kg.groceryerp.shared.audit.AuditLog;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import kg.groceryerp.shared.security.CurrentUser;
import kg.groceryerp.shared.web.ClientRequestInfo;
import kg.groceryerp.stores.api.StoreDirectory;
import kg.groceryerp.users.api.AuthenticationResult;
import kg.groceryerp.users.api.TokenSubject;
import kg.groceryerp.users.api.UserAccounts;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Сценарии входа и сеансов (API.md §5.1, SECURITY §2): вход, регистрация магазина, обновление,
 * выход, выход везде, смена пароля. Модуль auth стоит выше stores и users в графе модулей,
 * поэтому именно он соединяет создание магазина, первого OWNER и выдачу токенов.
 */
@Service
public class AuthService {

    private final UserAccounts users;
    private final StoreDirectory stores;
    private final RefreshSessions sessions;
    private final AccessTokenIssuer accessTokens;
    private final LoginRateLimiter rateLimiter;
    private final RegistrationProperties registration;
    private final AuditLog audit;
    private final TransactionTemplate transactions;

    public AuthService(UserAccounts users, StoreDirectory stores, RefreshSessions sessions,
                       AccessTokenIssuer accessTokens, LoginRateLimiter rateLimiter,
                       RegistrationProperties registration, AuditLog audit, TransactionTemplate transactions) {
        this.users = users;
        this.stores = stores;
        this.sessions = sessions;
        this.accessTokens = accessTokens;
        this.rateLimiter = rateLimiter;
        this.registration = registration;
        this.audit = audit;
        this.transactions = transactions;
    }

    /**
     * Вход (FR-001, FR-003, SECURITY §2.2). Проверка пароля фиксирует счётчик неудач и аудит
     * в своей транзакции; ошибка клиенту формируется уже после неё.
     */
    public SessionTokens login(String login, String password) {
        rateLimiter.check(ClientRequestInfo.ip());
        AuthenticationResult result = users.authenticate(login, password);
        return switch (result) {
            case AuthenticationResult.Success success -> transactions.execute(status -> startSession(success.subject()));
            case AuthenticationResult.InvalidCredentials ignored ->
                    throw new BusinessException(ErrorCode.AUTH_INVALID_CREDENTIALS);
            case AuthenticationResult.Locked locked ->
                    throw new BusinessException(ErrorCode.AUTH_LOCKED, Map.of("lockedUntil", locked.lockedUntil().toString()));
            case AuthenticationResult.Inactive ignored -> throw new BusinessException(ErrorCode.AUTH_USER_INACTIVE);
        };
    }

    /**
     * Регистрация магазина и первого OWNER (FR-009, D-016): магазин с KGS и Asia/Bishkek,
     * настройки по умолчанию, OWNER и сразу вход — всё в одной транзакции.
     */
    @Transactional
    public SessionTokens register(String storeName, String address, String ownerFullName, String login,
                                  String password, String inviteCode) {
        if (registration.inviteRequired() && !inviteMatches(inviteCode)) {
            throw BusinessException.forField(ErrorCode.INVITE_CODE_INVALID, "inviteCode");
        }
        long storeId = stores.createStore(storeName, address);
        TokenSubject owner = users.createOwner(storeId, ownerFullName, login, password);
        audit.record(AuditEvent.of(storeId, owner.userId(), AuditEventTypes.STORE_REGISTERED)
                .entity("store", storeId)
                .change(null, Map.of("storeName", storeName.strip())));
        return startSession(owner);
    }

    /** Ротация refresh (SECURITY §2.5); 401 — сеанс истёк, отозван или токен украден. */
    public SessionTokens refresh(String rawToken) {
        RefreshSessions.Rotation rotation = sessions.rotate(rawToken);
        return switch (rotation) {
            case RefreshSessions.Rotation.Rotated rotated ->
                    new SessionTokens(rotated.subject(), accessTokens.issue(rotated.subject()), rotated.refresh());
            case RefreshSessions.Rotation.Reused ignored -> throw new BusinessException(ErrorCode.AUTH_REFRESH_REUSED);
            case RefreshSessions.Rotation.Invalid ignored -> throw new BusinessException(ErrorCode.AUTH_REFRESH_INVALID);
        };
    }

    @Transactional
    public void logout(CurrentUser user, String rawToken) {
        sessions.endSession(rawToken, user.userId());
        audit.record(AuditEvent.of(user.storeId(), user.userId(), AuditEventTypes.LOGOUT).entity("user", user.userId()));
    }

    /** «Выйти на всех устройствах» (SECURITY §2.6). */
    @Transactional
    public void logoutEverywhere(CurrentUser user) {
        users.revokeAllSessions(user);
    }

    /** Смена своего пароля (FR-007): остальные сеансы завершены, этому браузеру — новые токены. */
    @Transactional
    public SessionTokens changePassword(CurrentUser user, String currentPassword, String newPassword) {
        TokenSubject subject = users.changePassword(user, currentPassword, newPassword);
        return startSession(subject);
    }

    private SessionTokens startSession(TokenSubject subject) {
        RefreshSessions.IssuedRefresh refresh = sessions.start(subject);
        return new SessionTokens(subject, accessTokens.issue(subject), refresh);
    }

    /** Сравнение за постоянное время, чтобы код нельзя было подобрать по времени ответа. */
    private boolean inviteMatches(String provided) {
        if (provided == null) {
            return false;
        }
        return MessageDigest.isEqual(registration.inviteCode().strip().getBytes(StandardCharsets.UTF_8),
                provided.strip().getBytes(StandardCharsets.UTF_8));
    }
}
