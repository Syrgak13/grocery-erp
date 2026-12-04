package kg.groceryerp.inventory.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * Потери запасов за период для P&L и отчёта по списаниям (FR-126, FR-153; ALGORITHMS §9.1, D-037/D-060).
 * Суммы — себестоимость, зафиксированная в строках документов. Отменённое списание вычитается в день отмены
 * (документ REVERSAL), поэтому прошлый период не меняется.
 */
public interface LossFigures {

    /** Группировка отчёта по списаниям. */
    enum Grouping {
        REASON, PRODUCT, CATEGORY
    }

    /**
     * Строка группы: {@code key} — причина, id товара или категории ({@code 0} — без категории);
     * {@code label} и {@code unit} — только для товара; {@code documents} — число документов списания.
     */
    record Row(String key, String label, String unit, long documents, BigDecimal quantity, BigDecimal cost) {
    }

    /** Итог списаний за период за вычетом отмен. */
    BigDecimal writeOffTotal(long storeId, LocalDate from, LocalDate to);

    /** Чистые недостачи инвентаризаций: недостачи − излишки по себестоимости (может быть отрицательным). */
    BigDecimal stockCountNet(long storeId, LocalDate from, LocalDate to);

    /** Списания по группировке; для CATEGORY нужна карта «товар → категория» ({@code 0} — без категории). */
    List<Row> writeOffs(long storeId, LocalDate from, LocalDate to, Grouping grouping, Map<Long, Long> categoryOfProduct);
}
