package kg.groceryerp.users.domain;

import java.util.Locale;
import java.util.regex.Pattern;

/** Логин: 3–40 символов {@code [A-Za-z0-9._-]}, хранится в нижнем регистре и уникален в системе (BR-123). */
public final class Logins {

    public static final String PATTERN = kg.groceryerp.users.api.LoginFormat.PATTERN;
    private static final Pattern COMPILED = Pattern.compile(PATTERN);

    private Logins() {
    }

    public static String normalize(String login) {
        return login.strip().toLowerCase(Locale.ROOT);
    }

    public static boolean isValid(String login) {
        return login != null && COMPILED.matcher(login.strip()).matches();
    }
}
