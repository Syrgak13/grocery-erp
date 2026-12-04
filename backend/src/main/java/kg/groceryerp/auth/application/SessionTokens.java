package kg.groceryerp.auth.application;

import kg.groceryerp.users.api.TokenSubject;

/** Результат входа, регистрации, refresh или смены пароля: access-токен в тело, refresh — в cookie. */
public record SessionTokens(TokenSubject subject, AccessTokenIssuer.AccessToken access,
                            RefreshSessions.IssuedRefresh refresh) {
}
