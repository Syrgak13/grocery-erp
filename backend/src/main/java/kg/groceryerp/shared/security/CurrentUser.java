package kg.groceryerp.shared.security;

import java.util.Set;

/**
 * Вошедший пользователь текущего запроса (SECURITY §2.4). Единственный источник {@code storeId}
 * для бизнес-логики (CLAUDE.md, правило 4; BR-121). Контроллер получает его параметром метода.
 *
 * @param permissions делегированные права из БД (не из токена, BR-212)
 */
public record CurrentUser(long userId, long storeId, Role role, Set<Permission> permissions,
                          boolean mustChangePassword) {

    public CurrentUser {
        permissions = Set.copyOf(permissions);
    }

    public boolean isOwner() {
        return role == Role.OWNER;
    }

    /** OWNER имеет все права; STAFF — только делегированные. */
    public boolean has(Permission permission) {
        return isOwner() || permissions.contains(permission);
    }
}
