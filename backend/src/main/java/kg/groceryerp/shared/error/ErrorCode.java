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
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR),

    // Sprint 1: вход, сеансы, пароли (API.md §3, §5.1; D-053)
    AUTH_INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED),
    AUTH_LOCKED(HttpStatus.LOCKED),
    AUTH_USER_INACTIVE(HttpStatus.UNAUTHORIZED),
    AUTH_REFRESH_INVALID(HttpStatus.UNAUTHORIZED),
    AUTH_REFRESH_REUSED(HttpStatus.UNAUTHORIZED),
    AUTH_PASSWORD_CHANGE_REQUIRED(HttpStatus.FORBIDDEN),
    CSRF_REJECTED(HttpStatus.FORBIDDEN),
    RATE_LIMITED(HttpStatus.TOO_MANY_REQUESTS),
    VALIDATION_PASSWORD_LENGTH(HttpStatus.BAD_REQUEST),
    PASSWORD_TOO_COMMON(HttpStatus.BAD_REQUEST),
    PASSWORD_EQUALS_LOGIN(HttpStatus.BAD_REQUEST),
    PASSWORD_SAME_AS_CURRENT(HttpStatus.BAD_REQUEST),
    PASSWORD_CURRENT_INVALID(HttpStatus.BAD_REQUEST),

    // Sprint 1: магазин и сотрудники (API.md §5.2, ACCEPTANCE_CRITERIA M02)
    USERNAME_TAKEN(HttpStatus.CONFLICT),
    INVITE_CODE_INVALID(HttpStatus.FORBIDDEN),
    USER_LIMIT_REACHED(HttpStatus.UNPROCESSABLE_CONTENT),
    USER_NOT_STAFF(HttpStatus.UNPROCESSABLE_CONTENT),
    LAST_OWNER(HttpStatus.CONFLICT),
    FIELD_NOT_EDITABLE(HttpStatus.BAD_REQUEST),
    VALIDATION_THRESHOLD_ORDER(HttpStatus.BAD_REQUEST),
    VERSION_CONFLICT(HttpStatus.CONFLICT),

    // Sprint 2: каталог (API.md §5.3, ACCEPTANCE_CRITERIA M03; D-056)
    VALIDATION_SORT_FIELD(HttpStatus.BAD_REQUEST),
    VALIDATION_PRICE(HttpStatus.BAD_REQUEST),
    BARCODE_CHECKSUM(HttpStatus.BAD_REQUEST),
    BARCODE_DUPLICATE(HttpStatus.CONFLICT),
    BARCODE_LIMIT(HttpStatus.UNPROCESSABLE_CONTENT),
    UNIT_LOCKED(HttpStatus.CONFLICT),
    SHELF_LIFE_WITHOUT_TRACKING(HttpStatus.BAD_REQUEST),
    CATEGORY_DEPTH(HttpStatus.UNPROCESSABLE_CONTENT),
    CATEGORY_NAME_TAKEN(HttpStatus.CONFLICT),
    CATEGORY_NOT_EMPTY(HttpStatus.CONFLICT),
    CATEGORY_ARCHIVED(HttpStatus.UNPROCESSABLE_CONTENT),

    // Sprint 3: поставщики, приёмка, склад (API.md §1.3, §5.4–5.6; D-057)
    PRODUCT_HAS_STOCK(HttpStatus.CONFLICT),
    PRODUCT_ARCHIVED(HttpStatus.UNPROCESSABLE_CONTENT),
    SUPPLIER_ARCHIVED(HttpStatus.UNPROCESSABLE_CONTENT),
    DOCUMENT_NOT_DRAFT(HttpStatus.CONFLICT),
    DOCUMENT_NOT_POSTED(HttpStatus.CONFLICT),
    EXPIRY_REQUIRED(HttpStatus.BAD_REQUEST),
    EXPIRY_NOT_ALLOWED(HttpStatus.BAD_REQUEST),
    EXPIRED_ON_RECEIPT(HttpStatus.UNPROCESSABLE_CONTENT),
    CONFIRMATION_REQUIRED(HttpStatus.UNPROCESSABLE_CONTENT),
    BATCH_ALREADY_USED(HttpStatus.CONFLICT),
    IDEMPOTENCY_KEY_REQUIRED(HttpStatus.BAD_REQUEST),
    IDEMPOTENCY_CONFLICT(HttpStatus.CONFLICT),
    REQUEST_IN_PROGRESS(HttpStatus.CONFLICT),
    CONCURRENCY_RETRY(HttpStatus.CONFLICT),

    // Sprint 4: списания, инвентаризация, импорт (D-058)
    STOCK_INSUFFICIENT(HttpStatus.CONFLICT),
    BATCH_SET_CHANGED(HttpStatus.CONFLICT),
    COUNT_STALE(HttpStatus.CONFLICT),
    BATCH_DEPLETED(HttpStatus.CONFLICT),
    REASON_REQUIRED(HttpStatus.UNPROCESSABLE_CONTENT),
    COMMENT_REQUIRED(HttpStatus.UNPROCESSABLE_CONTENT),
    REASON_EXPIRED_NOT_EXPIRED(HttpStatus.UNPROCESSABLE_CONTENT),
    COST_REQUIRED(HttpStatus.UNPROCESSABLE_CONTENT),
    IMPORT_INVALID(HttpStatus.UNPROCESSABLE_CONTENT);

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
