package kg.groceryerp.inventory.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import kg.groceryerp.catalog.api.ProductCatalog;
import kg.groceryerp.catalog.api.ProductSnapshot;
import kg.groceryerp.inventory.api.StockReceiving.DocumentRef;
import kg.groceryerp.inventory.domain.Batch;
import kg.groceryerp.inventory.domain.MovementType;
import kg.groceryerp.inventory.domain.ProductStock;
import kg.groceryerp.inventory.domain.WeightedAverageCost;
import kg.groceryerp.inventory.domain.WriteOff;
import kg.groceryerp.inventory.domain.WriteOffItem;
import kg.groceryerp.inventory.domain.WriteOffKind;
import kg.groceryerp.inventory.domain.WriteOffReason;
import kg.groceryerp.inventory.domain.WriteOffRules;
import kg.groceryerp.inventory.persistence.BatchRef;
import kg.groceryerp.inventory.persistence.BatchRepository;
import kg.groceryerp.inventory.persistence.DocumentIds;
import kg.groceryerp.inventory.persistence.ProductStockRepository;
import kg.groceryerp.inventory.persistence.WriteOffRepository;
import kg.groceryerp.shared.audit.AuditEvent;
import kg.groceryerp.shared.audit.AuditEventTypes;
import kg.groceryerp.shared.audit.AuditLog;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import kg.groceryerp.shared.idempotency.IdempotencyService;
import kg.groceryerp.shared.money.DecimalInput;
import kg.groceryerp.shared.security.CurrentUser;
import kg.groceryerp.shared.sequence.DocumentSequence;
import kg.groceryerp.shared.time.BusinessClock;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Списания (FR-121–FR-125, ALGORITHMS §5.4). Документ проводится сразу: ключ идемпотентности → блокировки
 * товаров и партий → проверки под блокировкой → номер → строки и движения WRITE_OFF → аудит.
 */
@Service
public class WriteOffService {

    public static final String DOC_TYPE = "WRITE_OFF";
    static final int MAX_LINES = 200;

    public record LineInput(Long batchId, String quantity, WriteOffReason reason, String comment) {
    }

    public record Outcome(WriteOff writeOff, boolean replayed) {
    }

    /** Истёкшая партия для массового списания: себестоимость по текущей средней (BR-102). */
    public record ExpiredBatch(Batch batch, ProductSnapshot product, BigDecimal unitCost, BigDecimal costAmount) {
    }

    public record ExpiredPreview(List<ExpiredBatch> batches, BigDecimal totalCost) {
    }

    private final WriteOffRepository writeOffs;
    private final BatchRepository batches;
    private final ProductStockRepository stocks;
    private final StockLedger ledger;
    private final DocumentIds ids;
    private final ProductCatalog catalog;
    private final IdempotencyService idempotency;
    private final DocumentSequence sequence;
    private final AuditLog audit;
    private final BusinessClock clock;

    public WriteOffService(WriteOffRepository writeOffs, BatchRepository batches, ProductStockRepository stocks,
                           StockLedger ledger, DocumentIds ids, ProductCatalog catalog, IdempotencyService idempotency,
                           DocumentSequence sequence, AuditLog audit, BusinessClock clock) {
        this.writeOffs = writeOffs;
        this.batches = batches;
        this.stocks = stocks;
        this.ledger = ledger;
        this.ids = ids;
        this.catalog = catalog;
        this.idempotency = idempotency;
        this.sequence = sequence;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Page<WriteOff> list(CurrentUser user, int page, int size) {
        Page<WriteOff> result = writeOffs.search(user.storeId(), PageRequest.of(page, size));
        result.forEach(w -> w.getItems().size());
        return result;
    }

    @Transactional(readOnly = true)
    public WriteOff get(CurrentUser user, long id) {
        WriteOff doc = writeOffs.findInStore(user.storeId(), id).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        doc.getItems().size();
        return doc;
    }

    @Transactional(readOnly = true)
    public Map<Long, Long> batchNumbers(CurrentUser user, WriteOff doc) {
        Set<Long> batchIds = new LinkedHashSet<>();
        doc.getItems().forEach(i -> batchIds.add(i.getBatchId()));
        Map<Long, Long> result = new HashMap<>();
        if (!batchIds.isEmpty()) {
            batches.findAllInStore(user.storeId(), batchIds).forEach(b -> result.put(b.getId(), b.getNumber()));
        }
        return result;
    }

    /** Обычное списание (FR-121): партия явно, количество ≤ остатка, причина и комментарий по BR-103, BR-105. */
    @Transactional
    public Outcome post(CurrentUser user, UUID key, List<LineInput> input) {
        List<LineInput> lines = input == null ? List.of() : input;
        if (lines.isEmpty()) {
            throw BusinessException.forField(ErrorCode.VALIDATION_REQUIRED, "lines");
        }
        if (lines.size() > MAX_LINES) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "lines", Map.of("max", MAX_LINES));
        }
        List<Long> batchIds = new ArrayList<>();
        List<String> comments = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            LineInput line = lines.get(i);
            String field = "lines[" + i + "].";
            if (line == null || line.batchId() == null) {
                throw BusinessException.forField(ErrorCode.VALIDATION_REQUIRED, field + "batchId");
            }
            comments.add(WriteOffRules.requireReasonAndComment(line.reason(), line.comment(), field));
            batchIds.add(line.batchId());
        }
        Map<Long, BatchRef> found = new HashMap<>();
        batches.refsInStore(user.storeId(), batchIds).forEach(b -> found.put(b.id(), b));
        Map<Long, ProductSnapshot> products = catalog.snapshots(user.storeId(),
                found.values().stream().map(BatchRef::productId).distinct().toList());
        List<BigDecimal> quantities = new ArrayList<>();
        StringBuilder canonical = new StringBuilder("write-off");
        for (int i = 0; i < lines.size(); i++) {
            LineInput line = lines.get(i);
            String field = "lines[" + i + "].";
            BatchRef batch = found.get(line.batchId());
            if (batch == null) {
                throw BusinessException.forField(ErrorCode.NOT_FOUND, field + "batchId");
            }
            BigDecimal quantity = DecimalInput.quantity(line.quantity(), products.get(batch.productId()).unit(),
                    field + "quantity");
            if (quantity.signum() <= 0) {
                throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, field + "quantity");
            }
            quantities.add(quantity);
            canonical.append('|').append(line.batchId()).append(';').append(quantity.toPlainString()).append(';')
                    .append(line.reason()).append(';').append(Objects.toString(comments.get(i), ""));
        }

        long id = ids.nextWriteOffId();
        var replay = idempotency.register(user.storeId(), key, "WRITE_OFF", IdempotencyService.hash(canonical.toString()),
                DOC_TYPE, id, user.userId());
        if (replay.isPresent()) {
            return new Outcome(get(user, replay.get().documentId()), true);
        }
        LocalDate today = clock.today();
        StockSession session = ledger.open(user.storeId(), user.userId(), today, new DocumentRef(DOC_TYPE, id),
                found.values().stream().map(BatchRef::productId).distinct().toList(), batchIds, false);
        Map<Long, BigDecimal> taken = new HashMap<>();
        for (int i = 0; i < lines.size(); i++) {
            String field = "lines[" + i + "].";
            Batch batch = session.batch(lines.get(i).batchId());
            WriteOffRules.requireExpiredForReason(lines.get(i).reason(), batch, today, field);
            BigDecimal alreadyTaken = taken.getOrDefault(batch.getId(), BigDecimal.ZERO);
            WriteOffRules.requireAvailable(quantities.get(i), batch.getQtyOnHand().subtract(alreadyTaken), field);
            taken.put(batch.getId(), alreadyTaken.add(quantities.get(i)));
        }
        long number = sequence.next(user.storeId(), DocumentSequence.WRITE_OFF);
        WriteOff doc = WriteOff.posted(id, user.storeId(), number, WriteOffKind.REGULAR, null, today, session.now(),
                user.userId());
        for (int i = 0; i < lines.size(); i++) {
            Batch batch = session.batch(lines.get(i).batchId());
            ProductSnapshot product = products.get(batch.getProductId());
            doc.addLine(batch.getId(), product.id(), product.name(), product.unit(), quantities.get(i),
                    lines.get(i).reason(), comments.get(i), session.avgCost(product.id()));
        }
        return new Outcome(finishIssue(user, session, doc), false);
    }

    /** Предпросмотр массового списания (BR-106): истёкшие партии с остатком и их стоимость. */
    @Transactional(readOnly = true)
    public ExpiredPreview previewExpired(CurrentUser user) {
        List<Batch> expired = batches.findExpiredWithStock(user.storeId(), clock.today());
        return preview(user.storeId(), expired);
    }

    /** FR-123: один документ на все истёкшие партии; набор изменился — 409 BATCH_SET_CHANGED. */
    @Transactional
    public Outcome postExpired(CurrentUser user, UUID key, Integer expectedBatchCount) {
        if (expectedBatchCount == null) {
            throw BusinessException.forField(ErrorCode.VALIDATION_REQUIRED, "expectedBatchCount");
        }
        if (expectedBatchCount < 1) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "expectedBatchCount");
        }
        long id = ids.nextWriteOffId();
        var replay = idempotency.register(user.storeId(), key, "WRITE_OFF_BULK",
                IdempotencyService.hash("bulk-expired|" + expectedBatchCount), DOC_TYPE, id, user.userId());
        if (replay.isPresent()) {
            return new Outcome(get(user, replay.get().documentId()), true);
        }
        LocalDate today = clock.today();
        List<BatchRef> candidates = batches.expiredRefs(user.storeId(), today);
        StockSession session = ledger.open(user.storeId(), user.userId(), today, new DocumentRef(DOC_TYPE, id),
                candidates.stream().map(BatchRef::productId).distinct().toList(),
                candidates.stream().map(BatchRef::id).toList(), false);
        // Под блокировкой: партия могла закончиться между чтением и блокировкой
        List<Batch> expired = candidates.stream().map(b -> session.batch(b.id()))
                .filter(b -> b != null && b.getQtyOnHand().signum() > 0 && b.isExpiredOn(today)).toList();
        if (expired.size() != expectedBatchCount) {
            throw new BusinessException(ErrorCode.BATCH_SET_CHANGED,
                    Map.of("expected", expectedBatchCount, "actual", expired.size()));
        }
        Map<Long, ProductSnapshot> products = catalog.snapshots(user.storeId(),
                expired.stream().map(Batch::getProductId).distinct().toList());
        long number = sequence.next(user.storeId(), DocumentSequence.WRITE_OFF);
        WriteOff doc = WriteOff.posted(id, user.storeId(), number, WriteOffKind.BULK_EXPIRED, null, today, session.now(),
                user.userId());
        for (Batch batch : expired) {
            ProductSnapshot product = products.get(batch.getProductId());
            doc.addLine(batch.getId(), product.id(), product.name(), product.unit(), batch.getQtyOnHand(),
                    WriteOffReason.EXPIRED, null, session.avgCost(product.id()));
        }
        return new Outcome(finishIssue(user, session, doc), false);
    }

    /**
     * Отмена списания, только OWNER (BR-104, AC-WO-07): сторнирующий документ возвращает количество в те же
     * партии по себестоимости строки; средняя пересчитывается по BR-001.
     */
    @Transactional
    public Outcome reverse(CurrentUser user, long originalId, UUID key) {
        if (!writeOffs.existsInStore(user.storeId(), originalId)) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        long id = ids.nextWriteOffId();
        var replay = idempotency.register(user.storeId(), key, "WRITE_OFF_REVERSAL",
                IdempotencyService.hash("reverse|" + originalId), DOC_TYPE, id, user.userId());
        if (replay.isPresent()) {
            return new Outcome(get(user, replay.get().documentId()), true);
        }
        WriteOff original = writeOffs.lockInStore(user.storeId(), originalId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        if (!original.canBeReversed()) {
            throw new BusinessException(ErrorCode.DOCUMENT_NOT_POSTED);
        }
        LocalDate today = clock.today();
        List<WriteOffItem> items = original.getItems();
        StockSession session = ledger.open(user.storeId(), user.userId(), today, new DocumentRef(DOC_TYPE, id),
                items.stream().map(WriteOffItem::getProductId).distinct().toList(),
                items.stream().map(WriteOffItem::getBatchId).distinct().toList(), false);
        long number = sequence.next(user.storeId(), DocumentSequence.WRITE_OFF);
        WriteOff reversal = WriteOff.posted(id, user.storeId(), number, WriteOffKind.REVERSAL, originalId, today,
                session.now(), user.userId());
        for (WriteOffItem item : items) {
            reversal.addLine(item.getBatchId(), item.getProductId(), item.getProductName(), item.getUnit(),
                    item.getQuantity(), item.getReason(), item.getComment(), item.getUnitCost());
        }
        writeOffs.saveAndFlush(reversal);
        for (WriteOffItem line : reversal.getItems()) {
            session.restore(session.batch(line.getBatchId()), line.getQuantity(), line.getUnitCost(),
                    MovementType.WRITE_OFF_REVERSAL, line.getId());
        }
        ledger.close(session);
        original.markReversed(user.userId(), session.now());
        writeOffs.saveAndFlush(original);
        audit.record(AuditEvent.of(user.storeId(), user.userId(), AuditEventTypes.DOCUMENT_CANCELLED)
                .entity("write_off", originalId)
                .change(Map.of("status", "POSTED"), Map.of("status", "REVERSED", "number", original.getNumber(),
                        "reversalId", id, "reversalNumber", number)));
        return new Outcome(reversal, false);
    }

    private WriteOff finishIssue(CurrentUser user, StockSession session, WriteOff doc) {
        writeOffs.saveAndFlush(doc);
        for (WriteOffItem line : doc.getItems()) {
            session.issue(session.batch(line.getBatchId()), line.getQuantity(), MovementType.WRITE_OFF, line.getId());
        }
        ledger.close(session);
        audit.record(AuditEvent.of(user.storeId(), user.userId(), AuditEventTypes.WRITE_OFF_POSTED)
                .entity("write_off", doc.getId())
                .change(null, Map.of("number", doc.getNumber(), "kind", doc.getKind().name(),
                        "lines", doc.getItems().size(), "totalCost", doc.getTotalCost().toPlainString())));
        return doc;
    }

    private ExpiredPreview preview(long storeId, List<Batch> expired) {
        List<Long> productIds = expired.stream().map(Batch::getProductId).distinct().toList();
        Map<Long, ProductSnapshot> products = catalog.snapshots(storeId, productIds);
        Map<Long, BigDecimal> avg = new HashMap<>();
        if (!productIds.isEmpty()) {
            for (ProductStock stock : stocks.findAll(storeId, productIds)) {
                avg.put(stock.getProductId(), stock.getAvgCost() == null ? BigDecimal.ZERO : stock.getAvgCost());
            }
        }
        List<ExpiredBatch> result = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO.setScale(2);
        for (Batch batch : expired) {
            BigDecimal unitCost = avg.getOrDefault(batch.getProductId(), BigDecimal.ZERO);
            BigDecimal amount = WeightedAverageCost.amount(batch.getQtyOnHand(), unitCost);
            total = total.add(amount);
            result.add(new ExpiredBatch(batch, products.get(batch.getProductId()), unitCost, amount));
        }
        return new ExpiredPreview(result, total);
    }
}
