package kg.groceryerp.users.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import kg.groceryerp.users.domain.Logins;

/** {@code POST /users} (API.md §5.2): роль всегда STAFF. Правила пароля — PasswordPolicy (SECURITY §2.1). */
public record CreateStaffRequest(
        @NotBlank @Size(max = 100) String fullName,
        @NotBlank @Pattern(regexp = Logins.PATTERN) String login,
        @NotNull String temporaryPassword) {
}
