package kg.groceryerp.suppliers.api;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Связь товар–поставщик (FR-044, BR-131, BR-132): свой срок поставки пары и последняя закупочная цена.
 * Приёмка обновляет цену при проведении, пополнение читает срок и поставщика последней приёмки.
 */
public interface ProductSuppliers {

    /** {@code leadTimeDays} — переопределение срока поставки пары или {@code null}. */
    record Link(long productId, long supplierId, Integer leadTimeDays, BigDecimal lastPurchasePrice,
                Instant lastPurchaseAt) {
    }

    /** Все пары магазина. */
    List<Link> links(long storeId);

    /** Пары одного товара, последние закупки сверху. */
    List<Link> linksOf(long storeId, long productId);

    /** Проведена приёмка: запомнить цену и время пары (создаёт пару, если её нет). */
    void recordPurchase(long storeId, long productId, long supplierId, BigDecimal unitCost, Instant at);

    /** Свой срок поставки пары: 0–60 дней или {@code null} — срок поставщика (создаёт пару, если её нет). */
    void setLeadTime(long storeId, long productId, long supplierId, Integer leadTimeDays);
}
