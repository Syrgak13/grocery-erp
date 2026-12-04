package kg.groceryerp.shared.security;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Маршрут доступен и пользователю с временным паролем (FR-008): профиль, смена пароля, выход.
 * Все остальные маршруты отвечают 403 {@code AUTH_PASSWORD_CHANGE_REQUIRED}, пока пароль не сменён.
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface AllowsTemporaryPassword {
}
