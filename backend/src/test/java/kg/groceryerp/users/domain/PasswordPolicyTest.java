package kg.groceryerp.users.domain;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Set;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import org.junit.jupiter.api.Test;

/** AC-AUTH-07, SECURITY §2.1: длина 8–128 в символах, список распространённых паролей, не равен логину. */
class PasswordPolicyTest {

    private final PasswordPolicy policy = new PasswordPolicy(Set.of("password123", "qwertyuiop"));

    @Test
    void AC_AUTH_07_sevenCharactersAreTooShort() {
        assertThatThrownBy(() -> policy.check("Abc-123", "user", "password"))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).code(), e -> ((BusinessException) e).field())
                .containsExactly(ErrorCode.VALIDATION_PASSWORD_LENGTH, "password");
    }

    @Test
    void lengthIsCountedInCharactersNotBytes() {
        assertThatCode(() -> policy.check("пароль-ок", "user", "password")).doesNotThrowAnyException();
        assertThatCode(() -> policy.check("🍎🍎🍎🍎🍎🍎🍎🍎", "user", "password")).doesNotThrowAnyException();
        assertThatThrownBy(() -> policy.check("x".repeat(129), "user", "password"))
                .extracting(e -> ((BusinessException) e).code()).isEqualTo(ErrorCode.VALIDATION_PASSWORD_LENGTH);
    }

    @Test
    void commonPasswordInAnyCaseIsRejected() {
        assertThatThrownBy(() -> policy.check("QwertyUIOP", "user", "newPassword"))
                .extracting(e -> ((BusinessException) e).code()).isEqualTo(ErrorCode.PASSWORD_TOO_COMMON);
    }

    @Test
    void passwordEqualToLoginIsRejected() {
        assertThatThrownBy(() -> policy.check("Aigul.Shop", "aigul.shop", "password"))
                .extracting(e -> ((BusinessException) e).code()).isEqualTo(ErrorCode.PASSWORD_EQUALS_LOGIN);
    }
}
