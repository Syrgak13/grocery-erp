package kg.groceryerp.shared.error;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Тело ответа об ошибке: RFC 9457 Problem Details с расширениями проекта
 * {@code code}, {@code message}, {@code params}, {@code errors}, {@code requestId}, {@code timestamp}.
 */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record ApiProblem(
        String type,
        String title,
        int status,
        String code,
        String message,
        Map<String, Object> params,
        List<FieldErrorView> errors,
        String requestId,
        Instant timestamp) {
}
