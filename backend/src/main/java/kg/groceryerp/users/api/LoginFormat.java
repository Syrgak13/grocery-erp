package kg.groceryerp.users.api;

/** Формат логина для DTO других модулей (API.md §5.1): 3–40 символов, латиница, цифры, {@code . _ -}. */
public final class LoginFormat {

    public static final String PATTERN = "^[A-Za-z0-9._-]{3,40}$";

    private LoginFormat() {
    }
}
