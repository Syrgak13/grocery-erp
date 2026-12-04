package kg.groceryerp.sales.api;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Что модуль sales даёт модулю возвратов (ALGORITHMS §5.3): проданное и уже возвращённое по строкам и
 * распределениям, блокировка продажи на время проведения возврата и учёт возвращённого. Сама продажа не
 * меняется (BR-096): растут только счётчики {@code returned_qty} и {@code returned_amount}.
 */
public interface SaleReturns {

    /** Часть строки из одной партии (BR-031). */
    record SoldPart(long allocationId, long batchId, BigDecimal quantity, BigDecimal returnedQty) {

        public BigDecimal returnable() {
            return quantity.subtract(returnedQty);
        }
    }

    /** Строка продажи: итог после всех скидок и себестоимость единицы, зафиксированные при продаже. */
    record SoldLine(long id, int lineNo, long productId, String productName, String unit, BigDecimal quantity,
                    BigDecimal totalAmount, BigDecimal lineDiscount, BigDecimal receiptDiscount, BigDecimal unitCost,
                    BigDecimal costAmount, BigDecimal returnedQty, BigDecimal returnedAmount, List<SoldPart> parts) {

        public BigDecimal returnable() {
            return quantity.subtract(returnedQty);
        }
    }

    record SoldSale(long id, long number, long cashierId, String paymentMethod, BigDecimal totalAmount,
                    LocalDate businessDate, Instant postedAt, List<SoldLine> lines) {
    }

    /** Продажа этого магазина без блокировки; чужая или несуществующая — пусто. */
    Optional<SoldSale> find(long storeId, long saleId);

    /** id продажи по номеру чека (FR-111: поиск по номеру). */
    Optional<Long> findIdByNumber(long storeId, long number);

    /**
     * {@code SELECT sale … FOR UPDATE} и свежее чтение строк: параллельные возвраты одного чека идут по очереди
     * (ALGORITHMS §5.3 п. 2). Только внутри транзакции.
     */
    Optional<SoldSale> lockForReturn(long storeId, long saleId);

    /** Возвращено по строке: количество, деньги и части по распределениям. */
    record Returned(long saleItemId, BigDecimal quantity, BigDecimal amount, List<ReturnedPart> parts) {
    }

    record ReturnedPart(long allocationId, BigDecimal quantity) {
    }

    /** Увеличивает счётчики возвращённого; CHECK в БД не даст превысить проданное. Только внутри транзакции. */
    void recordReturned(long storeId, List<Returned> lines);
}
