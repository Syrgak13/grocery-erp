package kg.groceryerp.inventory.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Партии со сроком и средняя себестоимость для оценки сроков и риска (FR-141, FR-181–FR-185). Только чтение:
 * остатки по-прежнему меняют лишь документы склада.
 */
public interface ExpiryStock {

    /**
     * Партия с остатком; {@code blocked} — заблокирована (FR-063), {@code markdownPrice} — уценка или
     * {@code null}.
     */
    record BatchStock(long batchId, long batchNumber, long productId, LocalDate expiryDate, BigDecimal qtyOnHand,
                      boolean blocked, BigDecimal markdownPrice) {
    }

    /** Средняя себестоимость (4 знака, {@code 0} без прихода) и день первой приёмки товара (BR-161). */
    record ProductCost(long productId, BigDecimal avgCost, LocalDate firstReceiptDate) {
    }

    /** Партии магазина с остатком больше 0 и сроком годности, активные и заблокированные. */
    List<BatchStock> batchesWithExpiry(long storeId);

    /** Все партии магазина с остатком больше 0 (со сроком и без), активные и заблокированные, в порядке FEFO. */
    List<BatchStock> batchesWithStock(long storeId);

    Map<Long, ProductCost> productCosts(long storeId, Collection<Long> productIds);

    /** Партия магазина независимо от остатка; чужая — пусто. */
    Optional<BatchStock> batch(long storeId, long batchId);

    /**
     * Проведённое списание магазина содержит строку по этой партии (ссылка действия «списать», FR-143);
     * {@code reason} — причина строки ({@code RETURN_TO_SUPPLIER} для возврата поставщику) или {@code null} — любая.
     */
    boolean writeOffHasBatch(long storeId, long writeOffId, long batchId, String reason);
}
