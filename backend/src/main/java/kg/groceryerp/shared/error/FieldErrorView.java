package kg.groceryerp.shared.error;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.Map;

/** Ошибка конкретного поля запроса: {@code lines[0].quantity}. */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record FieldErrorView(String field, String code, Map<String, Object> params) {
}
