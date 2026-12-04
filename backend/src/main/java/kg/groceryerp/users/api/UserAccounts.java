package kg.groceryerp.users.api;

import java.util.Optional;
import kg.groceryerp.shared.security.CurrentUser;

/** Что модуль users даёт модулю auth (ARCHITECTURE §4.3: только через пакет {@code api}). */
public interface UserAccounts {

    /** Первый OWNER нового магазина (FR-009). Пароль проверяется политикой (SECURITY §2.1). */
    TokenSubject createOwner(long storeId, String fullName, String login, String rawPassword);

    /** Проверка логина и пароля с учётом блокировки (FR-003); неудачи и успехи пишутся в аудит. */
    AuthenticationResult authenticate(String login, String rawPassword);

    /** Текущее состояние пользователя для выпуска токенов при refresh. */
    Optional<TokenSubject> tokenSubject(long userId);

    /** Профиль для {@code GET /auth/me} и ответа входа; пользователь ищется в пределах магазина. */
    UserProfile profile(long storeId, long userId);

    /** Смена своего пароля (FR-007): все сеансы аннулируются, вернётся новая версия токенов. */
    TokenSubject changePassword(CurrentUser user, String currentPassword, String newPassword);

    /** «Выйти на всех устройствах»: {@code token_version + 1} (SECURITY §2.6). */
    void revokeAllSessions(CurrentUser user);

    /** Имена сотрудников магазина для документов (кассир в чеке); чужие id просто отсутствуют. */
    java.util.Map<Long, String> fullNames(long storeId, java.util.Collection<Long> userIds);
}
