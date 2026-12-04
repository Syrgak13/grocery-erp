package kg.groceryerp.inventory.web;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.util.List;
import kg.groceryerp.inventory.application.StockCountService;
import kg.groceryerp.inventory.domain.AdjustmentReason;

/** Пакетный ввод факта (FR-082); {@code countedQty: null} сбрасывает строку. */
public record StockCountLinesRequest(List<Line> lines) {

    @Schema(name = "StockCountEntry")
    public record Line(Long productId,
                       @Schema(type = "string", nullable = true, example = "8.000") String countedQty,
                       AdjustmentReason reason, String comment, LocalDate expiryDate,
                       @Schema(type = "string", nullable = true, description = "Только OWNER, если у товара нет средней себестоимости",
                               example = "40.0000") String unitCost) {
    }

    List<StockCountService.Entry> entries() {
        return lines == null ? null : lines.stream().map(l -> l == null ? null
                : new StockCountService.Entry(l.productId(), l.countedQty(), l.reason(), l.comment(), l.expiryDate(),
                        l.unitCost())).toList();
    }
}
