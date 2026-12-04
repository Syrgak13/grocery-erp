package kg.groceryerp.users.web;

/** Временный пароль после сброса: показывается владельцу один раз и нигде не хранится в открытом виде. */
public record TemporaryPasswordResponse(String temporaryPassword) {
}
