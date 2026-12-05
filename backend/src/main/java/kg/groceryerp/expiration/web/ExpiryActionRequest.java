package kg.groceryerp.expiration.web;

import io.swagger.v3.oas.annotations.media.Schema;
import kg.groceryerp.expiration.application.ExpiryService;
import kg.groceryerp.expiration.domain.ExpiryAction;

/** Отметка выполнения действия (FR-143); для «списать» — ссылка на проведённое списание партии. */
@Schema(name = "ExpiryActionRequest")
record ExpiryActionRequest(Long batchId, ExpiryAction action,
                           @Schema(nullable = true, allowableValues = "WRITE_OFF") String linkedDocType,
                           @Schema(nullable = true) Long linkedDocId,
                           @Schema(nullable = true, maxLength = 500) String comment) {

    ExpiryService.MarkInput input() {
        return new ExpiryService.MarkInput(batchId, action, linkedDocType, linkedDocId, comment);
    }
}
