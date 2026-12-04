package kg.groceryerp.returns.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import kg.groceryerp.sales.api.SalesFigures.Grouping;

/**
 * Возвраты за период для финансовых отчётов (FR-118, BR-096, ALGORITHMS §9.1): по дню возврата, а не продажи.
 * Ключи группировок те же, что у {@link kg.groceryerp.sales.api.SalesFigures}: день — день возврата, товар и
 * категория — товар строки, кассир — кто оформил возврат, способ оплаты — способ возврата (D-061 п. 3).
 */
public interface ReturnFigures {

    /** {@code label} и {@code unit} — только для товара. Скидки — доли скидок возвращённых позиций (AC-DISC-08). */
    record Row(String key, String label, String unit, long returnCount, BigDecimal quantity, BigDecimal refund,
               BigDecimal lineDiscounts, BigDecimal receiptDiscounts, BigDecimal cost) {

        public BigDecimal discounts() {
            return lineDiscounts.add(receiptDiscounts);
        }
    }

    Row totals(long storeId, LocalDate from, LocalDate to);

    /** {@code categoryOf} — категория товара (0 — без категории), нужна только для {@link Grouping#CATEGORY}. */
    List<Row> grouped(long storeId, LocalDate from, LocalDate to, Grouping grouping, Map<Long, Long> categoryOf);
}
