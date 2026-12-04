package kg.groceryerp.inventory.web;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.time.LocalDate;
import kg.groceryerp.inventory.domain.StockCount;
import kg.groceryerp.inventory.domain.StockCountItem;

/** Строка списка инвентаризаций; суммы — только OWNER, у STAFF null (FR-087). */
public record StockCountListItem(long id, Long number, String scopeType, String status, LocalDate businessDate,
                                 Instant createdAt, Instant postedAt, int lineCount, int countedCount,
                                 @Schema(type = "string", nullable = true) String shortageCost,
                                 @Schema(type = "string", nullable = true) String surplusCost) {

    static StockCountListItem of(StockCount c, boolean owner) {
        int counted = (int) c.getItems().stream().filter(StockCountItem::isCounted).count();
        return new StockCountListItem(c.getId(), c.getNumber(), c.getScopeType().name(), c.getStatus().name(),
                c.getBusinessDate(), c.getCreatedAt(), c.getPostedAt(), c.getItems().size(), counted,
                owner && c.getShortageCost() != null ? c.getShortageCost().setScale(2).toPlainString() : null,
                owner && c.getSurplusCost() != null ? c.getSurplusCost().setScale(2).toPlainString() : null);
    }
}
