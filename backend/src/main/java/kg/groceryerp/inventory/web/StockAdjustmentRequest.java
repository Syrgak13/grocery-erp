package kg.groceryerp.inventory.web;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import kg.groceryerp.inventory.application.StockCountService;
import kg.groceryerp.inventory.domain.AdjustmentReason;

/** Быстрая корректировка одного товара (FR-086). */
public record StockAdjustmentRequest(Long productId, @Schema(type = "string", example = "8.000") String countedQty,
                                     AdjustmentReason reason, String comment, LocalDate expiryDate,
                                     @Schema(type = "string", nullable = true, example = "40.0000") String unitCost) {

    StockCountService.Entry entry() {
        return new StockCountService.Entry(productId, countedQty, reason, comment, expiryDate, unitCost);
    }
}
