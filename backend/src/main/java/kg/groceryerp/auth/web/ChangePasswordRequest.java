package kg.groceryerp.auth.web;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** {@code POST /auth/change-password} (FR-007): нужен текущий пароль. */
public record ChangePasswordRequest(@NotNull @Size(max = 128) String currentPassword, @NotNull String newPassword) {

    @Override
    public String toString() {
        return "ChangePasswordRequest[***]";
    }
}
