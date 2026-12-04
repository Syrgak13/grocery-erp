package kg.groceryerp.users.web;

import jakarta.validation.constraints.NotNull;
import java.util.Set;
import kg.groceryerp.shared.security.Permission;

/** {@code PUT /users/{id}/permissions}: полный набор делегированных прав, например {@code ["purchase.receive"]}. */
public record PermissionsRequest(@NotNull Set<@NotNull Permission> permissions) {
}
