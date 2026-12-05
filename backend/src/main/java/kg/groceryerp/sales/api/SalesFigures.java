package kg.groceryerp.sales.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * Агрегаты продаж для финансовых отчётов (FR-151, FR-152, FR-107; ALGORITHMS §9). Все суммы — уже
 * зафиксированные в строках чеков значения (BR-007), период — по дню продажи Asia/Bishkek включительно
 * (AC-REP-06). Сумма уценки уже входит в {@code gross}; скидки — строки и чека отдельно.
 */
public interface SalesFigures {

    /** Группировка отчёта о продажах (API.md §5.12); CATEGORY — по текущей категории товара. */
    enum Grouping {
        DAY, PRODUCT, CATEGORY, CASHIER, PAYMENT_METHOD
    }

    /**
     * Строка группы. {@code key}: дата {@code 2026-11-26}, id товара, категории ({@code 0} — без категории),
     * кассира или способ оплаты. {@code label} и {@code unit} заполнены только для товара (последнее
     * проданное название). {@code quantity} осмысленно только для товара.
     */
    record Row(String key, String label, String unit, long saleCount, BigDecimal quantity, BigDecimal gross,
               BigDecimal markdown, BigDecimal lineDiscounts, BigDecimal receiptDiscounts, BigDecimal revenue,
               BigDecimal cost) {

        public BigDecimal discounts() {
            return lineDiscounts.add(receiptDiscounts);
        }
    }

    /** Итоги периода: те же поля, что у строки группы. */
    Row totals(long storeId, LocalDate from, LocalDate to);

    /**
     * Строки по группировке. Для CATEGORY нужна карта «товар → категория» ({@code 0} — без категории):
     * категории живут в каталоге, а продажи читают только свои таблицы.
     */
    List<Row> grouped(long storeId, LocalDate from, LocalDate to, Grouping grouping, Map<Long, Long> categoryOfProduct);

    /**
     * Продано из партии за день (за вычетом возвращённого в неё) и себестоимость этих единиц по строкам
     * чеков — для оценки «сохранено от просрочки» (BR-167).
     */
    record BatchSale(long batchId, LocalDate day, BigDecimal quantity, BigDecimal cost) {
    }

    /** Продажи партий по дням продажи в периоде включительно, по возрастанию дня. */
    List<BatchSale> batchSales(long storeId, java.util.Collection<Long> batchIds, LocalDate from, LocalDate to);
}
