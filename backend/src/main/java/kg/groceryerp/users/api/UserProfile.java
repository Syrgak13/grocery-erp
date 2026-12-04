package kg.groceryerp.users.api;

import java.util.Set;
import kg.groceryerp.shared.security.Permission;
import kg.groceryerp.shared.security.Role;

/** Профиль вошедшего пользователя для {@code GET /auth/me}. */
public record UserProfile(long id, long storeId, String login, String fullName, Role role,
                          Set<Permission> permissions, boolean mustChangePassword) {
}
