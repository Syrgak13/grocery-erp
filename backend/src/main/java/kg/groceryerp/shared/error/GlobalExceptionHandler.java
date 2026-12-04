package kg.groceryerp.shared.error;

import jakarta.validation.ConstraintViolation;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import tools.jackson.databind.exc.UnrecognizedPropertyException;

/**
 * Единая точка преобразования исключений в RFC 9457 (ADR-0009, SECURITY §8.2).
 * Стек вызовов, SQL и имена классов в ответ не попадают; 500 пишется в журнал с requestId.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /** Атрибуты аннотаций Bean Validation, которые полезны клиенту для текста ошибки. */
    private static final Set<String> EXPOSED_ATTRIBUTES = Set.of("min", "max", "value", "inclusive", "integer", "fraction");

    private final ProblemFactory problems;

    public GlobalExceptionHandler(ProblemFactory problems) {
        this.problems = problems;
    }

    @ExceptionHandler(BusinessException.class)
    ResponseEntity<ApiProblem> business(BusinessException e) {
        List<FieldErrorView> errors = e.field() == null
                ? List.of()
                : List.of(new FieldErrorView(e.field(), e.code().name(), e.params()));
        ResponseEntity<ApiProblem> response = problems.response(problems.create(e.code(), e.params(), errors));
        Object retryAfter = e.params().get("retryAfterSeconds");
        if (e.code() == ErrorCode.RATE_LIMITED && retryAfter != null) {
            return ResponseEntity.status(response.getStatusCode())
                    .headers(response.getHeaders())
                    .header(HttpHeaders.RETRY_AFTER, String.valueOf(retryAfter))
                    .body(response.getBody());
        }
        return response;
    }

    /** VERSION_CONFLICT: запись изменили параллельно между чтением и сохранением (API.md §1.4). */
    @ExceptionHandler(OptimisticLockingFailureException.class)
    ResponseEntity<ApiProblem> optimisticLock(OptimisticLockingFailureException e) {
        return problems.response(problems.create(ErrorCode.VERSION_CONFLICT));
    }

    /**
     * Блокировка остатков не получена за lock_timeout (55P03) или взаимная блокировка (40P01):
     * клиент повторяет с тем же ключом идемпотентности (ALGORITHMS §7.1, BR-042).
     */
    @ExceptionHandler({PessimisticLockingFailureException.class, CannotAcquireLockException.class})
    ResponseEntity<ApiProblem> lockFailure(Exception e) {
        log.info("Lock not acquired: {}", e.getMessage());
        return problems.response(problems.create(ErrorCode.CONCURRENCY_RETRY));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ApiProblem> invalidBody(MethodArgumentNotValidException e) {
        List<FieldErrorView> errors = e.getBindingResult().getFieldErrors().stream()
                .map(GlobalExceptionHandler::toView)
                .toList();
        return problems.response(problems.create(ErrorCode.VALIDATION_FAILED, Map.of(), errors));
    }

    @ExceptionHandler(HandlerMethodValidationException.class)
    ResponseEntity<ApiProblem> invalidParameters(HandlerMethodValidationException e) {
        List<FieldErrorView> errors = e.getParameterValidationResults().stream()
                .flatMap(result -> result.getResolvableErrors().stream()
                        .map(error -> new FieldErrorView(
                                result.getMethodParameter().getParameterName(),
                                codeFor(error.getCodes()).name(),
                                Map.of())))
                .toList();
        return problems.response(problems.create(ErrorCode.VALIDATION_FAILED, Map.of(), errors));
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    ResponseEntity<ApiProblem> missingParameter(MissingServletRequestParameterException e) {
        var error = new FieldErrorView(e.getParameterName(), ErrorCode.VALIDATION_REQUIRED.name(), Map.of());
        return problems.response(problems.create(ErrorCode.VALIDATION_FAILED, Map.of(), List.of(error)));
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<ApiProblem> typeMismatch(MethodArgumentTypeMismatchException e) {
        var error = new FieldErrorView(e.getName(), ErrorCode.VALIDATION_FORMAT.name(), Map.of());
        return problems.response(problems.create(ErrorCode.VALIDATION_FAILED, Map.of(), List.of(error)));
    }

    /**
     * Неразборчивый JSON, неверное значение денег/количества или неизвестное поле при разборе тела.
     * Неизвестные поля отклоняются (FAIL_ON_UNKNOWN_PROPERTIES, SECURITY §3.2) — защита от mass assignment.
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ApiProblem> unreadable(HttpMessageNotReadableException e) {
        Throwable cause = e;
        while (cause != null) {
            if (cause instanceof BusinessException business) {
                return business(business);
            }
            if (cause instanceof UnrecognizedPropertyException unknown) {
                var error = new FieldErrorView(unknown.getPropertyName(), ErrorCode.VALIDATION_FORMAT.name(), Map.of());
                return problems.response(problems.create(ErrorCode.VALIDATION_FORMAT, Map.of(), List.of(error)));
            }
            cause = cause.getCause();
        }
        return problems.response(problems.create(ErrorCode.VALIDATION_FORMAT));
    }

    /** Файл больше лимита multipart (импорт товаров) — ошибка поля, а не 500. */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ResponseEntity<ApiProblem> uploadTooLarge(MaxUploadSizeExceededException e) {
        var error = new FieldErrorView("file", ErrorCode.VALIDATION_RANGE.name(), Map.of());
        return problems.response(problems.create(ErrorCode.VALIDATION_FAILED, Map.of(), List.of(error)));
    }

    @ExceptionHandler(NoResourceFoundException.class)
    ResponseEntity<ApiProblem> notFound(NoResourceFoundException e) {
        return problems.response(problems.create(ErrorCode.NOT_FOUND));
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    ResponseEntity<ApiProblem> methodNotAllowed(HttpRequestMethodNotSupportedException e) {
        return problems.response(problems.create(ErrorCode.METHOD_NOT_ALLOWED));
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    ResponseEntity<ApiProblem> unsupportedMediaType(HttpMediaTypeNotSupportedException e) {
        return problems.response(problems.create(ErrorCode.UNSUPPORTED_MEDIA_TYPE));
    }

    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<ApiProblem> accessDenied(AccessDeniedException e) {
        return problems.response(problems.create(ErrorCode.ACCESS_DENIED));
    }

    @ExceptionHandler(AuthenticationException.class)
    ResponseEntity<ApiProblem> unauthenticated(AuthenticationException e) {
        return problems.response(problems.create(ErrorCode.UNAUTHENTICATED));
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ApiProblem> unexpected(Exception e) {
        log.error("Unhandled exception", e);
        return problems.response(problems.create(ErrorCode.INTERNAL_ERROR));
    }

    private static FieldErrorView toView(FieldError error) {
        ErrorCode code = codeFor(error.getCodes());
        Map<String, Object> params = new LinkedHashMap<>();
        if (error.contains(ConstraintViolation.class)) {
            ConstraintViolation<?> violation = error.unwrap(ConstraintViolation.class);
            Map<String, Object> attributes = violation.getConstraintDescriptor().getAttributes();
            attributes.forEach((name, value) -> {
                        if (EXPOSED_ATTRIBUTES.contains(name)) {
                            params.put(name, String.valueOf(value));
                        }
                    });
        }
        return new FieldErrorView(error.getField(), code.name(), params);
    }

    /** Сопоставление аннотаций Bean Validation с кодами API. */
    static ErrorCode codeFor(String[] codes) {
        if (codes == null || codes.length == 0) {
            return ErrorCode.VALIDATION_FORMAT;
        }
        String constraint = codes[codes.length - 1];
        return switch (constraint) {
            case "NotNull", "NotBlank", "NotEmpty", "AssertTrue" -> ErrorCode.VALIDATION_REQUIRED;
            case "Size", "Min", "Max", "DecimalMin", "DecimalMax", "Positive", "PositiveOrZero",
                 "Negative", "NegativeOrZero", "Digits", "Past", "PastOrPresent", "Future", "FutureOrPresent" ->
                    ErrorCode.VALIDATION_RANGE;
            case "Pattern", "Email" -> ErrorCode.VALIDATION_PATTERN;
            default -> ErrorCode.VALIDATION_FORMAT;
        };
    }
}
