package kg.groceryerp.catalog.web;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import kg.groceryerp.catalog.domain.PriceChange;

/** Строка истории цен (FR-029); {@code oldPrice} пуст у первой цены товара. */
public record PriceChangeView(
        @Schema(type = "string", nullable = true, example = "50.00") String oldPrice,
        @Schema(type = "string", example = "55.00") String newPrice,
        long changedBy,
        Instant changedAt) {

    static PriceChangeView of(PriceChange change) {
        return new PriceChangeView(change.getOldPrice() == null ? null : change.getOldPrice().toPlainString(),
                change.getNewPrice().toPlainString(), change.getChangedBy(), change.getChangedAt());
    }
}
