package kg.groceryerp.inventory.web;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.time.LocalDate;
import kg.groceryerp.inventory.domain.WriteOff;

/** Строка списка списаний; {@code totalCost} — только OWNER, у STAFF всегда null (FR-127). */
public record WriteOffListItem(long id, long number, String kind, String status, LocalDate businessDate, Instant postedAt,
                               int lineCount,
                               @Schema(type = "string", nullable = true, example = "370.37") String totalCost) {

    static WriteOffListItem of(WriteOff w, boolean owner) {
        return new WriteOffListItem(w.getId(), w.getNumber(), w.getKind().name(), w.getStatus().name(),
                w.getBusinessDate(), w.getPostedAt(), w.getItems().size(),
                owner ? w.getTotalCost().setScale(2).toPlainString() : null);
    }
}
