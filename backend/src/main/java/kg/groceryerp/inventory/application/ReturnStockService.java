package kg.groceryerp.inventory.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import kg.groceryerp.catalog.api.ProductCatalog;
import kg.groceryerp.catalog.api.ProductSnapshot;
import kg.groceryerp.inventory.api.StockReceiving.DocumentRef;
import kg.groceryerp.inventory.api.StockReturning;
import kg.groceryerp.inventory.domain.Batch;
import kg.groceryerp.inventory.domain.MovementType;
import kg.groceryerp.inventory.domain.WriteOff;
import kg.groceryerp.inventory.domain.WriteOffItem;
import kg.groceryerp.inventory.domain.WriteOffReason;
import kg.groceryerp.inventory.persistence.BatchRepository;
import kg.groceryerp.inventory.persistence.DocumentIds;
import kg.groceryerp.inventory.persistence.WriteOffRepository;
import kg.groceryerp.shared.audit.AuditEvent;
import kg.groceryerp.shared.audit.AuditEventTypes;
import kg.groceryerp.shared.audit.AuditLog;
import kg.groceryerp.shared.sequence.DocumentSequence;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Приход возврата покупателя (ALGORITHMS §5.3, шаги 7–8; §9.3). Сначала все движения CUSTOMER_RETURN —
 * средняя пересчитывается по себестоимости строк продажи (BR-001, BR-002), — затем списание брака по
 * получившейся средней (BR-003). Итог по партии для брака — ноль (AC-RET-04).
 */
@Service
public class ReturnStockService implements StockReturning {

    private final StockLedger ledger;
    private final BatchRepository batches;
    private final WriteOffRepository writeOffs;
    private final DocumentIds ids;
    private final DocumentSequence sequence;
    private final ProductCatalog catalog;
    private final AuditLog audit;

    public ReturnStockService(StockLedger ledger, BatchRepository batches, WriteOffRepository writeOffs, DocumentIds ids,
                              DocumentSequence sequence, ProductCatalog catalog, AuditLog audit) {
        this.ledger = ledger;
        this.batches = batches;
        this.writeOffs = writeOffs;
        this.ids = ids;
        this.sequence = sequence;
        this.catalog = catalog;
        this.audit = audit;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, BatchInfo> batches(long storeId, Collection<Long> batchIds) {
        Map<Long, BatchInfo> result = new HashMap<>();
        if (!batchIds.isEmpty()) {
            batches.findAllInStore(storeId, batchIds).forEach(b -> result.put(b.getId(),
                    new BatchInfo(b.getId(), b.getNumber(), b.getProductId(), b.getExpiryDate())));
        }
        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public java.util.Optional<DamagedWriteOff> damagedWriteOff(long storeId, long customerReturnId) {
        return writeOffs.findByCustomerReturn(storeId, customerReturnId)
                .map(w -> new DamagedWriteOff(w.getId(), w.getNumber(), w.getTotalCost()));
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public DamagedWriteOff restock(long storeId, long userId, LocalDate businessDate, DocumentRef document,
                                   long customerReturnId, List<Line> lines) {
        TreeSet<Long> productIds = new TreeSet<>();
        TreeSet<Long> batchIds = new TreeSet<>();
        for (Line line : lines) {
            productIds.add(line.productId());
            line.parts().forEach(p -> batchIds.add(p.batchId()));
        }
        // Id списания — до блокировок, как во всех документах (D-058); номер — после них (ALGORITHMS §7.1)
        boolean anyDamaged = lines.stream().anyMatch(l -> l.parts().stream().anyMatch(Part::damaged));
        Long writeOffId = anyDamaged ? ids.nextWriteOffId() : null;
        StockSession session = ledger.open(storeId, userId, businessDate, document, productIds, batchIds, false);
        for (Line line : lines) {
            for (Part part : line.parts()) {
                Batch batch = requireBatch(session, part.batchId(), line.productId());
                session.restore(batch, part.quantity(), line.unitCost(), MovementType.CUSTOMER_RETURN,
                        line.returnItemId());
            }
        }
        DamagedWriteOff result = null;
        if (anyDamaged) {
            long number = sequence.next(storeId, DocumentSequence.WRITE_OFF);
            WriteOff doc = WriteOff.returnDamaged(writeOffId, storeId, number, customerReturnId, businessDate,
                    session.now(), userId);
            Map<Long, ProductSnapshot> products = catalog.snapshots(storeId, productIds);
            for (Line line : lines) {
                ProductSnapshot product = products.get(line.productId());
                for (Part part : line.parts()) {
                    if (part.damaged()) {
                        BigDecimal avg = session.avgCost(line.productId());
                        doc.addLine(part.batchId(), product.id(), product.name(), product.unit(), part.quantity(),
                                WriteOffReason.RETURN_DAMAGED, null, avg == null ? BigDecimal.ZERO : avg);
                    }
                }
            }
            writeOffs.saveAndFlush(doc);
            for (WriteOffItem item : doc.getItems()) {
                session.issue(session.batch(item.getBatchId()), item.getQuantity(), MovementType.WRITE_OFF, item.getId());
            }
            audit.record(AuditEvent.of(storeId, userId, AuditEventTypes.WRITE_OFF_POSTED)
                    .entity("write_off", doc.getId())
                    .change(null, Map.of("number", number, "kind", doc.getKind().name(), "lines", doc.getItems().size(),
                            "totalCost", doc.getTotalCost().toPlainString(), "customerReturnId", customerReturnId)));
            result = new DamagedWriteOff(doc.getId(), number, doc.getTotalCost());
        }
        ledger.close(session);
        return result;
    }

    private static Batch requireBatch(StockSession session, long batchId, long productId) {
        Batch batch = session.batch(batchId);
        if (batch == null || batch.getProductId() != productId) {
            throw new IllegalStateException("batch " + batchId + " of product " + productId + " is not in this store");
        }
        return batch;
    }
}
