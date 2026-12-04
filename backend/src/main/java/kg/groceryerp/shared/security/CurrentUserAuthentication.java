package kg.groceryerp.shared.security;

import java.util.List;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/** Аутентификация запроса после проверки JWT и состояния пользователя в БД. */
public final class CurrentUserAuthentication extends AbstractAuthenticationToken {

    private final CurrentUser user;

    CurrentUserAuthentication(CurrentUser user) {
        super(List.of(new SimpleGrantedAuthority("ROLE_" + user.role().name())));
        this.user = user;
        setAuthenticated(true);
    }

    @Override
    public Object getCredentials() {
        return "";
    }

    @Override
    public CurrentUser getPrincipal() {
        return user;
    }

    @Override
    public String getName() {
        return Long.toString(user.userId());
    }
}
