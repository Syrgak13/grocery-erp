package kg.groceryerp.inventory.application;

import java.util.List;
import java.util.Map;
import kg.groceryerp.inventory.api.StockReceiving.DocumentRef;
import kg.groceryerp.inventory.domain.Batch;
import kg.groceryerp.inventory.domain.WriteOffRules;
import kg.groceryerp.inventory.persistence.BatchRepository;
import kg.groceryerp.inventory.persistence.StockQueries;
import kg.groceryerp.catalog.api.ProductCatalog;
import kg.groceryerp.shared.audit.AuditEvent;
import kg.groceryerp.shared.money.DecimalInput;
import kg.groceryerp.shared.audit.AuditEventTypes;
import kg.groceryerp.shared.audit.AuditLog;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import kg.groceryerp.shared.security.CurrentUser;
import kg.groceryerp.shared.time.BusinessClock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Блокировка (FR-063) и уценка партии (FR-064), стоимость склада (FR-076). Только OWNER. */
@Service
public class BatchControlService {

    static final int MAX_REASON = 200;

    private final BatchRepository batches;
    private final StockLedger ledger;
    private final StockQueries queries;
    private final AuditLog audit;
    private final BusinessClock clock;
    private final ProductCatalog catalog;

    public BatchControlService(BatchRepository batches, StockLedger ledger, StockQueries queries, AuditLog audit,
                               BusinessClock clock, ProductCatalog catalog) {
        this.catalog = catalog;
        this.batches = batches;
        this.ledger = ledger;
        this.queries = queries;
        this.audit = audit;
        this.clock = clock;
    }

    /** Заблокированная партия не входит в «доступно» и не продаётся; списать её можно (FR-063). */
    @Transactional
    public Batch block(CurrentUser user, long id, String reason) {
        String clean = WriteOffRules.comment(false, reason, "");
        if (clean != null && clean.length() > MAX_REASON) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "reason", Map.of("max", MAX_REASON));
        }
        Batch batch = lock(user, id);
        batch.block(user.userId(), clean, clock.now());
        batches.save(batch);
        audit.record(AuditEvent.of(user.storeId(), user.userId(), AuditEventTypes.BATCH_BLOCKED)
                .entity("batch", id)
                .change(Map.of("status", "ACTIVE"), Map.of("status", "BLOCKED", "reason", clean == null ? "" : clean)));
        return batch;
    }

    @Transactional
    public Batch unblock(CurrentUser user, long id) {
        Batch batch = lock(user, id);
        batch.unblock();
        batches.save(batch);
        audit.record(AuditEvent.of(user.storeId(), user.userId(), AuditEventTypes.BATCH_UNBLOCKED)
                .entity("batch", id)
                .change(Map.of("status", "BLOCKED"), Map.of("status", batch.getStatus().name())));
        return batch;
    }

    /** Уценка партии (FR-064, BR-084): цена строго ниже текущей розничной цены товара. */
    @Transactional
    public Batch markDown(CurrentUser user, long id, String priceText) {
        java.math.BigDecimal price = DecimalInput.parse(priceText, 2, 2, ErrorCode.VALIDATION_AMOUNT, "price");
        if (price.signum() <= 0) {
            throw BusinessException.forField(ErrorCode.VALIDATION_PRICE, "price");
        }
        Batch batch = lock(user, id);
        java.math.BigDecimal before = batch.getMarkdownPrice();
        var product = catalog.snapshots(user.storeId(), List.of(batch.getProductId())).get(batch.getProductId());
        batch.markDown(price, product.retailPrice(), user.userId(), clock.now());
        batches.save(batch);
        audit.record(AuditEvent.of(user.storeId(), user.userId(), AuditEventTypes.BATCH_MARKDOWN_SET)
                .entity("batch", id)
                .change(Map.of("markdownPrice", before == null ? "" : before.toPlainString()),
                        Map.of("markdownPrice", price.toPlainString())));
        return batch;
    }

    @Transactional
    public Batch clearMarkdown(CurrentUser user, long id) {
        Batch batch = lock(user, id);
        java.math.BigDecimal before = batch.getMarkdownPrice();
        batch.clearMarkdown();
        batches.save(batch);
        if (before != null) {
            audit.record(AuditEvent.of(user.storeId(), user.userId(), AuditEventTypes.BATCH_MARKDOWN_CLEARED)
                    .entity("batch", id)
                    .change(Map.of("markdownPrice", before.toPlainString()), Map.of("markdownPrice", "")));
        }
        return batch;
    }

    /** AC-INV-05: сумма округлённых до 0,01 «остаток × средняя» по товарам. */
    public record StockValue(java.math.BigDecimal totalValue, int productCount, java.math.BigDecimal totalQty) {
    }

    @Transactional(readOnly = true)
    public StockValue stockValue(CurrentUser user) {
        var value = queries.stockValue(user.storeId());
        return new StockValue(value.totalValue(), value.productCount(), value.totalQty());
    }

    /** Блокировки в общем порядке: строка товара, затем партия (ALGORITHMS §7.1). */
    private Batch lock(CurrentUser user, long id) {
        var found = batches.refsInStore(user.storeId(), List.of(id)).stream().findFirst()
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        StockSession session = ledger.open(user.storeId(), user.userId(), clock.today(), new DocumentRef("BATCH", id),
                List.of(found.productId()), List.of(id), false);
        return session.batch(id);
    }

}
