package kg.groceryerp.inventory.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import kg.groceryerp.inventory.api.StockReceiving.DocumentRef;

/**
 * Расход товара продажей (FR-095, ALGORITHMS §5.2): FEFO по годным партиям (BR-030–BR-032), ручной выбор
 * партии (BR-033), себестоимость по средней (D-001). Цены и скидки считает касса: склад отдаёт только
 * партии, их цену уценки и среднюю себестоимость.
 */
public interface StockSelling {

    /** Строка чека: {@code manualBatchId} — партия, выбранная кассиром, или {@code null}. */
    record Demand(int lineNo, long productId, BigDecimal quantity, Long manualBatchId) {
    }

    /** Правила дня: «сегодня» по Бишкеку и запрет продажи в день срока (BR-020). */
    record Rules(LocalDate today, boolean blockOnExpiryDay) {
    }

    /** Часть строки из одной партии; {@code markdownPrice} — уценка партии или {@code null}. */
    record Part(long batchId, long batchNumber, LocalDate expiryDate, BigDecimal quantity, BigDecimal markdownPrice,
                boolean manual) {
    }

    /** Распределение строки; {@code unitCost} — средняя себестоимость на момент продажи (0, если прихода не было). */
    record LinePlan(int lineNo, long productId, BigDecimal unitCost, List<Part> parts) {
    }

    /** Предварительный расчёт без блокировок и записи: та же логика, что при проведении. */
    List<LinePlan> plan(long storeId, Rules rules, List<Demand> demands);

    /**
     * Проведение: блокировки товаров и партий в порядке ALGORITHMS §7.1, распределение под блокировкой,
     * движения SALE со ссылкой на строку документа ({@code lineIds} по номеру строки).
     */
    List<LinePlan> sell(long storeId, long userId, Rules rules, DocumentRef document, List<Demand> demands,
                        Map<Integer, Long> lineIds);
}
