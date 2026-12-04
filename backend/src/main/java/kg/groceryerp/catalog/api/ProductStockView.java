package kg.groceryerp.catalog.api;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.Map;
import java.util.Set;

/**
 * Остатки и себестоимость для карточки и списка товаров (FR-025, FR-072). Интерфейс объявлен в каталоге,
 * а реализует его склад: так склад зависит от каталога, а не наоборот, и граф модулей остаётся ацикличным.
 */
public interface ProductStockView {

    /** Остаток, доступно к продаже (без истёкших и заблокированных партий) и себестоимость. */
    record StockSummary(BigDecimal qtyOnHand, BigDecimal available, BigDecimal avgCost, BigDecimal lastPurchasePrice) {

        public static final StockSummary EMPTY = new StockSummary(BigDecimal.ZERO.setScale(3), BigDecimal.ZERO.setScale(3),
                null, null);
    }

    Map<Long, StockSummary> summaries(long storeId, Collection<Long> productIds);

    /** Товары, у которых что-то доступно к продаже: для фильтра «мало на остатке» (AC-INV-07, R1). */
    Set<Long> productsWithAvailableStock(long storeId);
}
