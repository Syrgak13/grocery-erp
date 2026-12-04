package kg.groceryerp.users.persistence;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import kg.groceryerp.shared.security.Role;
import kg.groceryerp.users.domain.UserAccount;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * Пользователи. Методы бизнес-сценариев принимают {@code storeId} (CLAUDE.md, правило 4).
 * Исключения — вход и проверка токена: магазин в этот момент ещё неизвестен, его определяет
 * сам пользователь. Такие методы помечены как «аутентификация» и не используются в сценариях.
 */
public interface UserAccountRepository extends Repository<UserAccount, Long> {

    UserAccount save(UserAccount user);

    UserAccount saveAndFlush(UserAccount user);

    @Query("select u from UserAccount u where u.storeId = :storeId and u.id = :id")
    Optional<UserAccount> findInStore(@Param("storeId") long storeId, @Param("id") long id);

    @Query("select u from UserAccount u where u.storeId = :storeId order by u.active desc, u.fullName, u.id")
    List<UserAccount> listInStore(@Param("storeId") long storeId);

    @Query("select count(u) from UserAccount u where u.storeId = :storeId and u.active = true")
    long countActive(@Param("storeId") long storeId);

    @Query("select count(u) from UserAccount u where u.storeId = :storeId and u.active = true and u.role = :role")
    long countActiveWithRole(@Param("storeId") long storeId, @Param("role") Role role);

    boolean existsByLogin(String login);

    /** Аутентификация: вход по логину; строка блокируется, чтобы счётчик неудач был точным (FR-003). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from UserAccount u where u.login = :login")
    Optional<UserAccount> lockByLoginForAuthentication(@Param("login") String login);

    /** Аутентификация: проверка access- и refresh-токена по {@code sub}. */
    @Query("select u from UserAccount u where u.id = :id")
    Optional<UserAccount> findForAuthentication(@Param("id") long id);

    /** Операторская команда сброса пароля OWNER (FR-008, D-011) — вне HTTP. */
    @Query("select u from UserAccount u where u.login = :login")
    Optional<UserAccount> findByLoginForOperator(@Param("login") String login);
}
