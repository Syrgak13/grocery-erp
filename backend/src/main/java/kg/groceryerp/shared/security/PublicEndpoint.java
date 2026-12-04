package kg.groceryerp.shared.security;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Маршрут доступен без входа. Таких маршрутов три (API.md §1): вход, refresh и регистрация магазина;
 * их пути перечислены в {@link SecurityConfig#PUBLIC_PATHS}, а совпадение проверяет {@link AccessAnnotationVerifier}.
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface PublicEndpoint {
}
