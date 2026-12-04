package kg.groceryerp.inventory.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Приход и сторно прихода для документа закупки (FR-052, FR-054, ALGORITHMS §5.1). Вызывается внутри
 * транзакции документа: партии, движения и средняя себестоимость фиксируются вместе с ним.
 */
public interface StockReceiving {

    record ReceiptLine(long lineId, long productId, BigDecimal quantity, BigDecimal unitCost, LocalDate expiryDate,
                       LocalDate productionDate) {
    }

    record ReceivedBatch(long lineId, long batchId, long batchNumber) {
    }

    /** Документ-источник движения: тип (PURCHASE) и id. */
    record DocumentRef(String type, long id) {
    }

    List<ReceivedBatch> receive(long storeId, long userId, DocumentRef document, LocalDate businessDate,
                                List<ReceiptLine> lines);

    /**
     * Сторно прихода: каждая партия должна быть нетронутой, иначе {@code BATCH_ALREADY_USED}.
     * Количество списывается по текущей средней (BR-192); средняя не меняется.
     */
    void reverseReceipt(long storeId, long userId, DocumentRef document, LocalDate businessDate, List<Long> batchIds);

    /** Короткие номера партий для показа в документе (FR-065). */
    Map<Long, Long> batchNumbers(long storeId, Collection<Long> batchIds);
}
