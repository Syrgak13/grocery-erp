package kg.groceryerp.inventory.web;

import java.util.List;
import kg.groceryerp.inventory.domain.StockCountScope;

/** Создание инвентаризации (FR-081): ALL, CATEGORY с {@code categoryId} или LIST с {@code productIds}. */
public record StockCountRequest(StockCountScope scopeType, Long categoryId, List<Long> productIds) {
}
