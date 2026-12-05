package kg.groceryerp.expiration.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Спрос и годный остаток товаров для пополнения (BR-170, BR-173). D и риск партий считаются тем же кодом,
 * что и оценка риска (BR-161, BR-162, ARCHITECTURE §4.4), чтобы экраны «Риск» и «Пополнение» не расходились.
 */
public interface DemandOutlook {

    /**
     * Годная незаблокированная партия со сроком: дни продажи (BR-160) и количество, которое не успеет продаться
     * до срока при спросе D по FEFO (для штучных — целое вверх, D-038).
     */
    record BatchOutlook(long batchId, LocalDate expiryDate, int sellDays, BigDecimal quantity, BigDecimal riskQty) {
    }

    /**
     * @param dailyDemand D, 4 знака
     * @param netSold     продано за вычетом возвратов за {@code periodDays}
     * @param periodDays  N — дни, за которые посчитан D
     * @param goodStock   остаток годных незаблокированных партий (истёкшие и заблокированные не входят)
     * @param batches     партии этого остатка со сроком, в порядке FEFO
     */
    record ProductOutlook(long productId, BigDecimal dailyDemand, BigDecimal netSold, int periodDays,
                          BigDecimal goodStock, List<BatchOutlook> batches) {
    }

    LocalDate today();

    /** Прогноз по товарам магазина; товар без продаж и остатка тоже есть в ответе (D = 0). */
    Map<Long, ProductOutlook> outlook(long storeId, Collection<Long> productIds);
}
