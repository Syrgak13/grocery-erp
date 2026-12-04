package kg.groceryerp.users.application;

import java.time.Instant;
import java.util.Set;
import kg.groceryerp.shared.security.Permission;
import kg.groceryerp.shared.security.Role;

/** Сотрудник в списке и карточке P21 (FR-017): без хеша пароля и служебных полей входа. */
public record StaffMember(long id, String fullName, String login, Role role, boolean active,
                          Set<Permission> permissions, Instant lastLoginAt, boolean mustChangePassword,
                          Instant createdAt) {
}
