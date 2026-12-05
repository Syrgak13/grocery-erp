package kg.groceryerp.purchases.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Заказы поставщику для пополнения (FR-060, BR-150–BR-152): ожидаемые поставки и черновик заказа из рекомендаций.
 * Заказ создаётся только действием пользователя (BR-178).
 */
public interface PurchaseOrders {

    /** Строка открытого заказа с ожидаемым количеством больше 0. */
    record OpenLine(long orderId, long orderNumber, long supplierId, long productId, LocalDate expectedDate,
                    BigDecimal expectedQty) {
    }

    List<OpenLine> openLines(long storeId);

    /** Строка черновика: количество, снимок рекомендации и объяснения (JSON) — FR-194. */
    record DraftLine(long productId, BigDecimal quantity, BigDecimal recommendedQty, String explanation) {
    }

    /**
     * Черновик заказа (статус DRAFT). Поставщик должен быть действующим, товары — действующими товарами магазина.
     *
     * @return id заказа
     */
    long createDraft(long storeId, long userId, long supplierId, LocalDate expectedDate, List<DraftLine> lines);
}
