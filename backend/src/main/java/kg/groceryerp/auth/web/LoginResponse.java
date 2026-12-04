package kg.groceryerp.auth.web;

/** Ответ входа, регистрации, refresh и смены пароля: access-токен в теле, refresh — в httpOnly cookie. */
public record LoginResponse(String accessToken, long expiresIn, MeResponse user) {
}
