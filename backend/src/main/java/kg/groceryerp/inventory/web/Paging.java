package kg.groceryerp.inventory.web;

import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import kg.groceryerp.shared.web.PageResponse;

/** Общие проверки маршрутов склада: страница и заголовки идемпотентности. */
final class Paging {

    static final String IDEMPOTENCY_KEY = "Idempotency-Key";
    static final String REPLAYED = "Idempotent-Replayed";

    private Paging() {
    }

    static void check(int page, int size) {
        if (page < 0) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "page");
        }
        if (size < 1 || size > PageResponse.MAX_SIZE) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "size");
        }
    }
}
