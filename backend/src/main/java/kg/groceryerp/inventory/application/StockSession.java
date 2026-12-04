package kg.groceryerp.inventory.application;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import kg.groceryerp.inventory.api.StockReceiving.DocumentRef;
import kg.groceryerp.inventory.domain.Batch;
import kg.groceryerp.inventory.domain.FefoAllocator;
import kg.groceryerp.inventory.domain.MovementType;
import kg.groceryerp.inventory.domain.ProductStock;
import kg.groceryerp.inventory.domain.StockMovement;
import kg.groceryerp.inventory.persistence.BatchRepository;
import kg.groceryerp.inventory.persistence.StockMovementRepository;
import kg.groceryerp.shared.sequence.DocumentSequence;

/**
 * Заблокированные строки остатков и партий одного документа (ALGORITHMS §7.1). Получается только из
 * {@link StockLedger#open}, закрывается {@link StockLedger#close}: так документ не может изменить
 * остаток в обход порядка блокировок и журнала движений (CLAUDE.md, правило 5).
 */
public final class StockSession {

    final long storeId;
    final long userId;
    final LocalDate businessDate;
    final Instant now;
    final DocumentRef document;
    final Map<Long, ProductStock> stocks;
    final Map<Long, Batch> batches;
    private final BatchRepository batchRepository;
    private final StockMovementRepository movements;
    private final DocumentSequence sequence;

    StockSession(long storeId, long userId, LocalDate businessDate, Instant now, DocumentRef document,
                 Map<Long, ProductStock> stocks, Map<Long, Batch> batches, BatchRepository batchRepository,
                 StockMovementRepository movements, DocumentSequence sequence) {
        this.storeId = storeId;
        this.userId = userId;
        this.businessDate = businessDate;
        this.now = now;
        this.document = document;
        this.stocks = stocks;
        this.batches = batches;
        this.batchRepository = batchRepository;
        this.movements = movements;
        this.sequence = sequence;
    }

    public Instant now() {
        return now;
    }

    /** Учётный остаток товара сейчас, под блокировкой. */
    public BigDecimal qtyOnHand(long productId) {
        return stock(productId).getQtyOnHand();
    }

    /** Текущая средняя себестоимость; {@code null}, если товар ни разу не приходовался. */
    public BigDecimal avgCost(long productId) {
        return stock(productId).getAvgCost();
    }

    /** Заблокированная партия; {@code null}, если её нет в документе (чужая или не найдена). */
    public Batch batch(long batchId) {
        return batches.get(batchId);
    }

    /** Партии товара с остатком, заблокированные в этой сессии, по возрастанию id. */
    public List<Batch> batchesOf(long productId) {
        return batches.values().stream().filter(b -> b.getProductId() == productId)
                .sorted(Comparator.comparing(Batch::getId)).toList();
    }

    /**
     * Расход из партии по текущей средней (BR-003): средняя не меняется. Возвращает движение со
     * зафиксированной себестоимостью единицы.
     */
    public StockMovement issue(Batch batch, BigDecimal quantity, MovementType type, Long lineId) {
        ProductStock stock = stock(batch.getProductId());
        BigDecimal unitCost = stock.getAvgCost() == null ? BigDecimal.ZERO : stock.getAvgCost();
        batch.issue(quantity);
        stock.issue(quantity, now);
        batchRepository.save(batch);
        return movements.save(StockMovement.of(storeId, batch, type, quantity.negate(), unitCost, unitCost,
                stock.getQtyOnHand(), document.type(), document.id(), lineId, businessDate, now, userId));
    }

    /** Недостача без партии (BR-034): распределение по FEFO, заблокированные — последними (D-058). */
    public List<StockMovement> issueFefo(long productId, BigDecimal quantity, MovementType type, Long lineId) {
        List<Batch> own = batchesOf(productId);
        List<FefoAllocator.Candidate> candidates = own.stream()
                .map(b -> new FefoAllocator.Candidate(b.getId(), b.getExpiryDate(), b.getReceivedAt(), b.getQtyOnHand(),
                        b.isBlocked()))
                .toList();
        var plan = FefoAllocator.allocate(candidates, quantity)
                .orElseThrow(() -> new IllegalStateException("batches do not cover product stock " + productId));
        List<StockMovement> result = new ArrayList<>();
        for (FefoAllocator.Allocation part : plan) {
            result.add(issue(batches.get(part.batchId()), part.quantity(), type, lineId));
        }
        return result;
    }

    /** Возврат в ту же партию с себестоимостью {@code unitCost}; средняя пересчитывается по BR-001 (BR-104). */
    public StockMovement restore(Batch batch, BigDecimal quantity, BigDecimal unitCost, MovementType type, Long lineId) {
        ProductStock stock = stock(batch.getProductId());
        batch.restore(quantity);
        BigDecimal avgAfter = stock.addBack(quantity, unitCost, now);
        batchRepository.save(batch);
        return movements.save(StockMovement.of(storeId, batch, type, quantity, unitCost, avgAfter, stock.getQtyOnHand(),
                document.type(), document.id(), lineId, businessDate, now, userId));
    }

    /** Новая партия не от поставщика (излишек инвентаризации, начальный остаток): движение прихода. */
    public Batch createBatch(long productId, String sourceType, long sourceId, LocalDate expiryDate, BigDecimal quantity,
                             BigDecimal unitCost, MovementType type, Long lineId) {
        ProductStock stock = stock(productId);
        long number = sequence.next(storeId, DocumentSequence.BATCH);
        Batch batch = batchRepository.save(Batch.received(storeId, number, productId, sourceType, sourceId, now,
                expiryDate, null, quantity, unitCost));
        BigDecimal avgAfter = stock.addBack(quantity, unitCost, now);
        movements.save(StockMovement.of(storeId, batch, type, quantity, unitCost, avgAfter, stock.getQtyOnHand(),
                document.type(), document.id(), lineId, businessDate, now, userId));
        batches.put(batch.getId(), batch);
        return batch;
    }

    private ProductStock stock(long productId) {
        ProductStock stock = stocks.get(productId);
        if (stock == null) {
            throw new IllegalStateException("product " + productId + " is not locked in this session");
        }
        return stock;
    }
}
