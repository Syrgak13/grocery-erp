package kg.groceryerp.inventory.web;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/** Стоимость склада по средней себестоимости (FR-076): только OWNER. */
public record StockValueView(@Schema(type = "string", example = "125430.75") String totalValue, int productCount,
                             @Schema(type = "string", example = "1520.500") String totalQty, Instant asOf) {
}
