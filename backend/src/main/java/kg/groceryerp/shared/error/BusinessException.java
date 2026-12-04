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
    private final String field;

    public BusinessException(ErrorCode code) {
        this(code, Map.of());
    }

    public BusinessException(ErrorCode code, Map<String, Object> params) {
        this(code, params, null);
    }

    private BusinessException(ErrorCode code, Map<String, Object> params, String field) {
        super(code.name());
        this.code = code;
        this.params = Map.copyOf(params);
        this.field = field;
    }

    /**
     * Ошибка, относящаяся к конкретному полю запроса: интерфейс покажет её у поля
     * ({@code errors[0].field}), прямой клиент API — по коду верхнего уровня.
     */
    public static BusinessException forField(ErrorCode code, String field) {
        return new BusinessException(code, Map.of(), field);
    }

    /** То же, что {@link #forField(ErrorCode, String)}, с параметрами для текста ошибки. */
    public static BusinessException forField(ErrorCode code, String field, Map<String, Object> params) {
        return new BusinessException(code, params, field);
    }

    /** Имя поля запроса или {@code null}, если ошибка относится ко всему запросу. */
    public String field() {
        return field;
    }

    public ErrorCode code() {
        return code;
    }

    public Map<String, Object> params() {
        return params;
    }
}
