package kg.groceryerp.inventory.application;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;
import kg.groceryerp.catalog.api.ProductCatalog;
import kg.groceryerp.inventory.api.StockReceiving;
import kg.groceryerp.inventory.domain.Batch;
import kg.groceryerp.inventory.domain.MovementType;
import kg.groceryerp.inventory.domain.ProductStock;
import kg.groceryerp.inventory.domain.StockMovement;
import kg.groceryerp.inventory.persistence.BatchRepository;
import kg.groceryerp.inventory.persistence.ProductStockRepository;
import kg.groceryerp.inventory.persistence.StockMovementRepository;
import kg.groceryerp.inventory.persistence.StockQueries;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import kg.groceryerp.shared.sequence.DocumentSequence;
import kg.groceryerp.shared.time.BusinessClock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Единственное место, где меняются остатки (CLAUDE.md, правило 5): партия, движение и строка
 * {@code product_stock} обновляются вместе, в транзакции вызывающего документа.
 */
@Service
public class StockLedger implements StockReceiving {

    private final ProductStockRepository stocks;
    private final BatchRepository batches;
    private final StockMovementRepository movements;
    private final StockQueries queries;
    private final DocumentSequence sequence;
    private final ProductCatalog catalog;
    private final BusinessClock clock;

    public StockLedger(ProductStockRepository stocks, BatchRepository batches, StockMovementRepository movements,
                       StockQueries queries, DocumentSequence sequence, ProductCatalog catalog, BusinessClock clock) {
        this.stocks = stocks;
        this.batches = batches;
        this.movements = movements;
        this.queries = queries;
        this.sequence = sequence;
        this.catalog = catalog;
        this.clock = clock;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public List<ReceivedBatch> receive(long storeId, long userId, DocumentRef document, LocalDate businessDate,
                                       List<ReceiptLine> lines) {
        Instant now = clock.now();
        Map<Long, ProductStock> locked = lockProducts(storeId, lines.stream().map(ReceiptLine::productId).toList(), now);
        List<ReceivedBatch> result = new ArrayList<>();
        for (ReceiptLine line : lines) {
            ProductStock stock = locked.get(line.productId());
            // Номер партии — после блокировок товаров (порядок блокировок одинаков во всех процессах)
            long number = sequence.next(storeId, DocumentSequence.BATCH);
            Batch batch = batches.save(Batch.received(storeId, number, line.productId(), Batch.SOURCE_PURCHASE,
                    line.lineId(), now, line.expiryDate(), line.productionDate(), line.quantity(), line.unitCost()));
            BigDecimal avgAfter = stock.receive(line.quantity(), line.unitCost(), businessDate, now);
            movements.save(StockMovement.of(storeId, batch, MovementType.RECEIPT, line.quantity(), line.unitCost(),
                    avgAfter, stock.getQtyOnHand(), document.type(), document.id(), line.lineId(), businessDate, now,
                    userId));
            result.add(new ReceivedBatch(line.lineId(), batch.getId(), number));
        }
        locked.values().forEach(stocks::save);
        // FR-030: после первого движения единицу товара изменить нельзя
        locked.keySet().forEach(productId -> catalog.markHasMovements(storeId, productId));
        return result;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void reverseReceipt(long storeId, long userId, DocumentRef document, LocalDate businessDate,
                               List<Long> batchIds) {
        Instant now = clock.now();
        // Только id и товар: загруженная до блокировки сущность вернулась бы из lockAll устаревшей
        var found = batches.refsInStore(storeId, batchIds);
        Map<Long, ProductStock> locked = lockProducts(storeId,
                found.stream().map(kg.groceryerp.inventory.persistence.BatchRef::productId).toList(), now);
        List<Batch> lockedBatches = batches.lockAll(storeId, batchIds);
        // BR-192: отменить можно, только если из партий ничего не продали и не списали
        if (lockedBatches.size() != batchIds.size() || lockedBatches.stream().anyMatch(b -> !b.isUntouched())
                || movements.anyOtherThan(storeId, batchIds, MovementType.RECEIPT)) {
            throw new BusinessException(ErrorCode.BATCH_ALREADY_USED);
        }
        for (Batch batch : lockedBatches) {
            ProductStock stock = locked.get(batch.getProductId());
            BigDecimal quantity = batch.getQtyOnHand();
            BigDecimal unitCost = stock.getAvgCost();
            batch.issue(quantity);
            stock.issue(quantity, now);
            batches.save(batch);
            movements.save(StockMovement.of(storeId, batch, MovementType.RECEIPT_REVERSAL, quantity.negate(), unitCost,
                    unitCost, stock.getQtyOnHand(), document.type(), document.id(), batch.getSourceId(), businessDate,
                    now, userId));
        }
        locked.values().forEach(stocks::save);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, Long> batchNumbers(long storeId, java.util.Collection<Long> batchIds) {
        if (batchIds.isEmpty()) {
            return Map.of();
        }
        return batches.findAllInStore(storeId, batchIds).stream().collect(Collectors.toMap(Batch::getId, Batch::getNumber));
    }

    /**
     * Блокирует товары документа, затем партии (ALGORITHMS §7.1): либо перечисленные {@code batchIds}, либо,
     * при {@code allBatchesOfProducts}, все партии с остатком этих товаров. Партии чужого магазина просто
     * не попадают в сессию.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public StockSession open(long storeId, long userId, LocalDate businessDate, DocumentRef document,
                             java.util.Collection<Long> productIds, java.util.Collection<Long> batchIds,
                             boolean allBatchesOfProducts) {
        Instant now = clock.now();
        Map<Long, ProductStock> locked = productIds.isEmpty() ? new java.util.HashMap<>()
                : new java.util.HashMap<>(lockProducts(storeId, new ArrayList<>(productIds), now));
        List<Batch> lockedBatches;
        if (allBatchesOfProducts) {
            lockedBatches = productIds.isEmpty() ? List.of() : batches.lockWithStockOf(storeId, productIds);
        } else {
            lockedBatches = batchIds.isEmpty() ? List.of() : batches.lockAll(storeId, batchIds);
        }
        Map<Long, Batch> byId = new java.util.HashMap<>();
        lockedBatches.forEach(b -> byId.put(b.getId(), b));
        return new StockSession(storeId, userId, businessDate, now, document, locked, byId, batches, movements, sequence);
    }

    /** Сохраняет строки остатков; первое движение товара запрещает менять его единицу (FR-030). */
    @Transactional(propagation = Propagation.MANDATORY)
    public void close(StockSession session) {
        session.stocks.values().forEach(stocks::save);
        session.stocks.keySet().forEach(productId -> catalog.markHasMovements(session.storeId, productId));
    }

    /** Строки product_stock: создать недостающие и заблокировать по возрастанию product_id, lock_timeout 5 с. */
    private Map<Long, ProductStock> lockProducts(long storeId, List<Long> productIds, Instant now) {
        TreeSet<Long> ordered = new TreeSet<>(productIds);
        queries.setLockTimeout();
        queries.ensureStockRows(storeId, ordered, now);
        return stocks.lockAll(storeId, ordered).stream()
                .collect(Collectors.toMap(ProductStock::getProductId, Function.identity()));
    }
}
