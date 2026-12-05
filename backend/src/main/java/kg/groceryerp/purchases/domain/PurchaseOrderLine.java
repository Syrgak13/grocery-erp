package kg.groceryerp.purchases.domain;

import java.math.BigDecimal;

/**
 * Проверенная строка черновика заказа. {@code recommendedQty} и {@code explanation} (JSON) — снимок рекомендации
 * пополнения на момент создания (FR-194), у строк, добавленных вручную, — {@code null}.
 */
public record PurchaseOrderLine(long productId, BigDecimal quantity, BigDecimal recommendedQty, String explanation) {
}
