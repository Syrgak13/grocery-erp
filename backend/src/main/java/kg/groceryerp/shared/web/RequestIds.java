package kg.groceryerp.shared.web;

import java.util.UUID;
import org.slf4j.MDC;

/** Идентификатор текущего запроса: заголовок {@code X-Request-Id}, поле журнала и ответа об ошибке. */
public final class RequestIds {

    public static final String HEADER = "X-Request-Id";
    public static final String MDC_KEY = "requestId";

    private RequestIds() {
    }

    /** Текущий id или {@code null}, если код выполняется вне HTTP-запроса. */
    public static String current() {
        return MDC.get(MDC_KEY);
    }

    /** Принимаем id от прокси только в виде UUID — защита от подделки строк журнала. */
    static boolean isValid(String candidate) {
        if (candidate == null || candidate.length() != 36) {
            return false;
        }
        try {
            return UUID.fromString(candidate).toString().equals(candidate.toLowerCase());
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
