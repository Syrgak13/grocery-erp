package kg.groceryerp.users.domain;

import java.util.Locale;
import java.util.Set;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;

/**
 * Правила пароля (SECURITY §2.1, ASVS V2.1): 8–128 символов Unicode без требований к составу,
 * не из списка распространённых паролей и не равен логину. Длина считается в кодовых точках,
 * чтобы эмодзи и кириллица считались по одному символу.
 */
public final class PasswordPolicy {

    public static final int MIN_LENGTH = 8;
    public static final int MAX_LENGTH = 128;

    private final Set<String> commonPasswords;

    /** @param commonPasswords распространённые пароли в нижнем регистре */
    public PasswordPolicy(Set<String> commonPasswords) {
        this.commonPasswords = Set.copyOf(commonPasswords);
    }

    /**
     * @param field имя поля запроса, к которому относится ошибка ({@code password}, {@code newPassword})
     */
    public void check(String password, String login, String field) {
        int length = password == null ? 0 : password.codePointCount(0, password.length());
        if (length < MIN_LENGTH || length > MAX_LENGTH) {
            throw BusinessException.forField(ErrorCode.VALIDATION_PASSWORD_LENGTH, field);
        }
        String lower = password.toLowerCase(Locale.ROOT);
        if (login != null && lower.equals(Logins.normalize(login))) {
            throw BusinessException.forField(ErrorCode.PASSWORD_EQUALS_LOGIN, field);
        }
        if (commonPasswords.contains(lower)) {
            throw BusinessException.forField(ErrorCode.PASSWORD_TOO_COMMON, field);
        }
    }

    public int size() {
        return commonPasswords.size();
    }
}
