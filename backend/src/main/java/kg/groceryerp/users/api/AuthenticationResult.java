package kg.groceryerp.users.api;

import java.time.Instant;

/** Итог проверки логина и пароля (SECURITY §2.2). Модуль auth превращает его в ответ API. */
public sealed interface AuthenticationResult {

    record Success(TokenSubject subject) implements AuthenticationResult {
    }

    /** Неверный логин или пароль — один ответ для обоих случаев. */
    record InvalidCredentials() implements AuthenticationResult {
    }

    /** 5 неудач за 15 минут (FR-003). */
    record Locked(Instant lockedUntil) implements AuthenticationResult {
    }

    /** Пароль верный, но учётная запись отключена (AC-STORE-02, D-054). */
    record Inactive() implements AuthenticationResult {
    }
}
