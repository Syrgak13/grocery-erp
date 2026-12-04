package kg.groceryerp.shared.security;

import java.util.Set;

/**
 * Состояние пользователя, нужное для проверки каждого запроса: активен ли он, совпадает ли версия
 * токенов, роль, магазин и права. Загружается модулем users через {@link PrincipalSource}.
 */
public record PrincipalData(long userId, long storeId, Role role, boolean active, int tokenVersion,
                            boolean mustChangePassword, Set<Permission> permissions) {

    public PrincipalData {
        permissions = Set.copyOf(permissions);
    }

    public CurrentUser toCurrentUser() {
        return new CurrentUser(userId, storeId, role, permissions, mustChangePassword);
    }
}
