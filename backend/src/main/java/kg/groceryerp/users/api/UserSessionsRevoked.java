package kg.groceryerp.users.api;

/**
 * Событие: сеансы пользователя больше недействительны (FR-006) — деактивация, смена или сброс
 * пароля, «выйти на всех устройствах». Модуль auth отзывает refresh-цепочки в той же транзакции.
 * Даже без обработчика старые токены не пройдут: {@code token_version} уже увеличена.
 */
public record UserSessionsRevoked(long userId) {
}
