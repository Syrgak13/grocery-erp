package kg.groceryerp.users.api;

import kg.groceryerp.shared.security.Role;

/** Чьи токены выпускаются: утверждения access JWT {@code sub}, {@code store}, {@code role}, {@code tv}. */
public record TokenSubject(long userId, long storeId, Role role, int tokenVersion, boolean active) {
}
