package kg.groceryerp.inventory.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import kg.groceryerp.inventory.api.StockReceiving.DocumentRef;

/**
 * Возврат товара покупателем на склад (ALGORITHMS §5.3, шаги 7–8): приход CUSTOMER_RETURN в исходную партию по
 * себестоимости строки продажи (BR-002, BR-035) с пересчётом средней; брак сразу списывается документом
 * RETURN_DAMAGED по текущей средней (BR-094). Какие партии и сколько — решает модуль возвратов.
 */
public interface StockReturning {

    /** Срок и номер партии — чтобы решить, истекла ли она, и показать её пользователю. */
    record BatchInfo(long id, long number, long productId, LocalDate expiryDate) {

        /** Истекла (BR-020): срок раньше сегодняшнего дня или сегодня, если магазин запрещает продажу в день срока. */
        public boolean expiredOn(LocalDate today, boolean blockOnExpiryDay) {
            return expiryDate != null && (expiryDate.isBefore(today) || blockOnExpiryDay && expiryDate.isEqual(today));
        }
    }

    Map<Long, BatchInfo> batches(long storeId, Collection<Long> batchIds);

    /** Часть строки возврата в одну партию; {@code damaged} — сразу списать как брак. */
    record Part(long batchId, BigDecimal quantity, boolean damaged) {
    }

    /** Строка возврата: {@code unitCost} — себестоимость единицы исходной строки продажи. */
    record Line(long returnItemId, long productId, BigDecimal unitCost, List<Part> parts) {
    }

    /** Списание брака, если оно было: id, номер и себестоимость. */
    record DamagedWriteOff(long id, long number, BigDecimal totalCost) {
    }

    /** Списание брака по возврату, если оно было. */
    java.util.Optional<DamagedWriteOff> damagedWriteOff(long storeId, long customerReturnId);

    /**
     * Проведение: блокировки товаров и партий (ALGORITHMS §7.1), движения CUSTOMER_RETURN, затем — для брака —
     * документ списания RETURN_DAMAGED, ссылающийся на {@code customerReturnId}. Возвращает списание или {@code null}.
     * Только внутри транзакции документа возврата.
     */
    DamagedWriteOff restock(long storeId, long userId, LocalDate businessDate, DocumentRef document,
                            long customerReturnId, List<Line> lines);
}
