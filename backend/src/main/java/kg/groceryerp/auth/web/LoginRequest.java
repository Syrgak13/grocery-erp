package kg.groceryerp.auth.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import kg.groceryerp.users.api.LoginFormat;

/** {@code POST /auth/login}. Длина пароля 1–128 — не раскрывает политику паролей (API.md §5.1). */
public record LoginRequest(
        @NotBlank @Pattern(regexp = LoginFormat.PATTERN) String login,
        @NotNull @Size(min = 1, max = 128) String password) {

    @Override
    public String toString() {
        return "LoginRequest[login=" + login + ", password=***]";
    }
}
