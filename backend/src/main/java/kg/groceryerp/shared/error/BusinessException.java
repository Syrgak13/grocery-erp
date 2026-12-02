package kg.groceryerp.shared.error;

import java.util.Map;

/**
 * Нарушение бизнес-правила или некорректный запрос, о котором нужно сообщить клиенту.
 * Несёт только код и параметры; текст и HTTP-статус выбирает обработчик ошибок.
 * В {@code params} нельзя класть данные, скрытые от роли пользователя (API.md §3).
 */
public class BusinessException extends RuntimeException {

    private final ErrorCode code;
    private final transient Map<String, Object> params;

    public BusinessException(ErrorCode code) {
        this(code, Map.of());
    }

    public BusinessException(ErrorCode code, Map<String, Object> params) {
        super(code.name());
        this.code = code;
        this.params = Map.copyOf(params);
    }

    public ErrorCode code() {
        return code;
    }

    public Map<String, Object> params() {
        return params;
    }
}
