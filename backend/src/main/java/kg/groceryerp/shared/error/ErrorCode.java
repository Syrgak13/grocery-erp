package kg.groceryerp.shared.error;

import org.springframework.http.HttpStatus;

/**
 * Стабильные машинные коды ошибок API (ADR-0009, API.md §3).
 * Код — часть контракта: клиент переводит его по ключу {@code errors.<CODE>}.
 * Новые коды добавляются вместе с функциями, которые их выдают.
 */
public enum ErrorCode {
    VALIDATION_FAILED(HttpStatus.BAD_REQUEST),
    VALIDATION_REQUIRED(HttpStatus.BAD_REQUEST),
    VALIDATION_RANGE(HttpStatus.BAD_REQUEST),
    VALIDATION_PATTERN(HttpStatus.BAD_REQUEST),
    VALIDATION_FORMAT(HttpStatus.BAD_REQUEST),
    VALIDATION_AMOUNT(HttpStatus.BAD_REQUEST),
    VALIDATION_QUANTITY_SCALE(HttpStatus.BAD_REQUEST),
    UNAUTHENTICATED(HttpStatus.UNAUTHORIZED),
    ACCESS_DENIED(HttpStatus.FORBIDDEN),
    NOT_FOUND(HttpStatus.NOT_FOUND),
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED),
    UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR);

    private final HttpStatus status;

    ErrorCode(HttpStatus status) {
        this.status = status;
    }

    public HttpStatus status() {
        return status;
    }

    /** Значение поля {@code type}: {@code /problems/stock-insufficient}. */
    public String typeUri() {
        return "/problems/" + name().toLowerCase().replace('_', '-');
    }
}
