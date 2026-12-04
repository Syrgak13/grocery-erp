package kg.groceryerp.auth.web;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import kg.groceryerp.users.api.LoginFormat;

/**
 * {@code POST /stores/register} (API.md §5.2, FR-009). Валюта и часовой пояс не принимаются (FR-012),
 * поля языка нет (D-026). Правила пароля — PasswordPolicy: длину проверяет она, чтобы ответ был
 * {@code VALIDATION_PASSWORD_LENGTH} (AC-AUTH-07).
 */
public record RegisterStoreRequest(
        @NotBlank @Size(max = 120) String storeName,
        @Size(max = 300) String address,
        @NotBlank @Size(max = 100) String ownerFullName,
        @NotBlank @Pattern(regexp = LoginFormat.PATTERN) String login,
        @NotNull String password,
        @Size(max = 100) String inviteCode,
        @NotNull @AssertTrue Boolean acceptTerms) {

    @Override
    public String toString() {
        return "RegisterStoreRequest[storeName=" + storeName + ", login=" + login + ", password=***]";
    }
}
