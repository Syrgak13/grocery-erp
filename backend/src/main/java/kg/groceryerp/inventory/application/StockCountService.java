package kg.groceryerp.inventory.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import kg.groceryerp.catalog.api.ProductCatalog;
import kg.groceryerp.catalog.api.ProductSnapshot;
import kg.groceryerp.inventory.api.StockReceiving.DocumentRef;
import kg.groceryerp.inventory.domain.AdjustmentReason;
import kg.groceryerp.inventory.domain.Batch;
import kg.groceryerp.inventory.domain.MovementType;
import kg.groceryerp.inventory.domain.StockCount;
import kg.groceryerp.inventory.domain.StockCountItem;
import kg.groceryerp.inventory.domain.StockCountRules;
import kg.groceryerp.inventory.domain.StockCountScope;
import kg.groceryerp.inventory.domain.StockCountStatus;
import kg.groceryerp.inventory.domain.WriteOffRules;
import kg.groceryerp.inventory.persistence.DocumentIds;
import kg.groceryerp.inventory.persistence.ProductStockRepository;
import kg.groceryerp.inventory.persistence.StockCountRepository;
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
 * Инвентаризация и быстрая корректировка (FR-081–FR-087, ALGORITHMS §5.5). Разница считается от остатка
 * на момент проведения; если он изменился после ввода факта, проведение сначала возвращает 409 COUNT_STALE,
 * а с подтверждением помечает такие строки (AC-ADJ-04, D-058).
 */
@Service
public class StockCountService {

    public static final String DOC_TYPE = "STOCK_COUNT";
    static final int MAX_LIST = 1000;
    static final int MAX_ENTRIES = 500;
    static final BigDecimal MAX_QUANTITY = new BigDecimal("999999");
    static final BigDecimal MAX_UNIT_COST = new BigDecimal("1000000");

    public record Entry(Long productId, String countedQty, AdjustmentReason reason, String comment, LocalDate expiryDate,
                        String unitCost) {
    }

    public record Outcome(StockCount count, boolean replayed) {
    }

    private final StockCountRepository counts;
    private final ProductStockRepository stocks;
    private final StockLedger ledger;
    private final DocumentIds ids;
    private final ProductCatalog catalog;
    private final IdempotencyService idempotency;
    private final DocumentSequence sequence;
    private final AuditLog audit;
    private final BusinessClock clock;

    public StockCountService(StockCountRepository counts, ProductStockRepository stocks, StockLedger ledger,
                             DocumentIds ids, ProductCatalog catalog, IdempotencyService idempotency,
                             DocumentSequence sequence, AuditLog audit, BusinessClock clock) {
        this.counts = counts;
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
    public Page<StockCount> list(CurrentUser user, StockCountStatus status, boolean includeQuick, int page, int size) {
        Page<StockCount> result = counts.search(user.storeId(), status, includeQuick, PageRequest.of(page, size));
        result.forEach(c -> c.getItems().size());
        return result;
    }

    @Transactional(readOnly = true)
    public StockCount get(CurrentUser user, long id) {
        StockCount count = counts.findInStore(user.storeId(), id).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        count.getItems().size();
        return count;
    }

    /** Учётный остаток сейчас — для строк черновика, где факт ещё не введён. */
    @Transactional(readOnly = true)
    public Map<Long, BigDecimal> bookQuantities(CurrentUser user, StockCount count) {
        if (count.getStatus() != StockCountStatus.DRAFT) {
            return null;
        }
        Map<Long, BigDecimal> result = new HashMap<>();
        if (!count.getItems().isEmpty()) {
            stocks.findAll(user.storeId(), count.getItems().stream().map(StockCountItem::getProductId).toList())
                    .forEach(s -> result.put(s.getProductId(), s.getQtyOnHand()));
        }
        return result;
    }

    /** Создание (FR-081): все активные товары, категория с подкатегориями или список. */
    @Transactional
    public StockCount create(CurrentUser user, StockCountScope scope, Long categoryId, List<Long> productIds) {
        if (scope == null) {
            throw BusinessException.forField(ErrorCode.VALIDATION_REQUIRED, "scopeType");
        }
        List<Long> ids;
        switch (scope) {
            case ALL -> ids = catalog.activeProductIds(user.storeId(), null);
            case CATEGORY -> {
                if (categoryId == null) {
                    throw BusinessException.forField(ErrorCode.VALIDATION_REQUIRED, "categoryId");
                }
                ids = catalog.activeProductIds(user.storeId(), categoryId);
            }
            case LIST -> {
                if (productIds == null || productIds.isEmpty()) {
                    throw BusinessException.forField(ErrorCode.VALIDATION_REQUIRED, "productIds");
                }
                if (productIds.size() > MAX_LIST) {
                    throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "productIds", Map.of("max", MAX_LIST));
                }
                ids = new ArrayList<>(new LinkedHashSet<>(productIds));
            }
            default -> throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "scopeType");
        }
        Map<Long, ProductSnapshot> products = catalog.snapshots(user.storeId(), ids);
        if (scope == StockCountScope.LIST) {
            for (int i = 0; i < ids.size(); i++) {
                ProductSnapshot product = products.get(ids.get(i));
                if (product == null) {
                    throw BusinessException.forField(ErrorCode.NOT_FOUND, "productIds[" + i + "]");
                }
                if (!product.active()) {
                    throw BusinessException.forField(ErrorCode.PRODUCT_ARCHIVED, "productIds[" + i + "]");
                }
            }
        }
        if (ids.isEmpty()) {
            throw BusinessException.forField(ErrorCode.VALIDATION_REQUIRED, "productIds");
        }
        List<ProductSnapshot> lines = ids.stream().map(products::get).filter(Objects::nonNull).toList();
        StockCount count = StockCount.draft(this.ids.nextStockCountId(), user.storeId(), scope,
                scope == StockCountScope.CATEGORY ? categoryId : null, lines, clock.now(), user.userId());
        return counts.saveAndFlush(count);
    }

    /** Ввод фактических количеств пакетом (FR-082); {@code countedQty = null} сбрасывает строку. */
    @Transactional
    public StockCount enter(CurrentUser user, long id, List<Entry> input) {
        List<Entry> entries = input == null ? List.of() : input;
        if (entries.isEmpty()) {
            throw BusinessException.forField(ErrorCode.VALIDATION_REQUIRED, "lines");
        }
        if (entries.size() > MAX_ENTRIES) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "lines", Map.of("max", MAX_ENTRIES));
        }
        if (!counts.existsInStore(user.storeId(), id)) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        StockCount count = counts.lockInStore(user.storeId(), id).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        count.requireDraft();
        if (count.getScopeType() == StockCountScope.QUICK) {
            throw new BusinessException(ErrorCode.DOCUMENT_NOT_DRAFT);
        }
        Map<Long, BigDecimal> book = new HashMap<>();
        stocks.findAll(user.storeId(), entries.stream().map(Entry::productId).filter(Objects::nonNull).toList())
                .forEach(s -> book.put(s.getProductId(), s.getQtyOnHand()));
        var now = clock.now();
        for (int i = 0; i < entries.size(); i++) {
            Entry entry = entries.get(i);
            String field = "lines[" + i + "].";
            if (entry == null || entry.productId() == null) {
                throw BusinessException.forField(ErrorCode.VALIDATION_REQUIRED, field + "productId");
            }
            StockCountItem item = count.item(entry.productId());
            if (item == null) {
                throw BusinessException.forField(ErrorCode.NOT_FOUND, field + "productId");
            }
            if (entry.countedQty() == null) {
                item.clear();
                continue;
            }
            apply(user, item, entry, field, book.getOrDefault(item.getProductId(), BigDecimal.ZERO.setScale(3)), now);
        }
        count.touch(now);
        return counts.saveAndFlush(count);
    }

    @Transactional
    public void delete(CurrentUser user, long id) {
        StockCount count = counts.lockInStore(user.storeId(), id).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        count.requireDraft();
        counts.delete(count);
    }

    /** Проведение (FR-082–FR-085): строки без факта пропускаются; изменился учёт — 409 COUNT_STALE без подтверждения. */
    @Transactional
    public Outcome post(CurrentUser user, long id, UUID key, boolean confirmChanged) {
        if (!counts.existsInStore(user.storeId(), id)) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        var replay = idempotency.register(user.storeId(), key, "STOCK_COUNT_POST",
                IdempotencyService.hash("post|" + id + "|" + confirmChanged), DOC_TYPE, id, user.userId());
        if (replay.isPresent()) {
            return new Outcome(get(user, replay.get().documentId()), true);
        }
        StockCount count = counts.lockInStore(user.storeId(), id).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        count.requireDraft();
        if (count.getScopeType() == StockCountScope.QUICK) {
            throw new BusinessException(ErrorCode.DOCUMENT_NOT_DRAFT);
        }
        if (count.getItems().stream().noneMatch(StockCountItem::isCounted)) {
            throw BusinessException.forField(ErrorCode.VALIDATION_REQUIRED, "lines");
        }
        postLocked(user, count, confirmChanged);
        audit.record(AuditEvent.of(user.storeId(), user.userId(), AuditEventTypes.STOCK_COUNT_POSTED)
                .entity("stock_count", id)
                .change(null, Map.of("number", count.getNumber(), "shortageCost", count.getShortageCost().toPlainString(),
                        "surplusCost", count.getSurplusCost().toPlainString())));
        return new Outcome(count, false);
    }

    /** Быстрая корректировка одного товара (FR-086, AC-ADJ-07): документ из одной строки, проводится сразу. */
    @Transactional
    public Outcome adjust(CurrentUser user, UUID key, Entry entry) {
        if (entry == null || entry.productId() == null) {
            throw BusinessException.forField(ErrorCode.VALIDATION_REQUIRED, "productId");
        }
        if (entry.countedQty() == null) {
            throw BusinessException.forField(ErrorCode.VALIDATION_REQUIRED, "countedQty");
        }
        ProductSnapshot product = catalog.snapshots(user.storeId(), List.of(entry.productId())).get(entry.productId());
        if (product == null) {
            throw BusinessException.forField(ErrorCode.NOT_FOUND, "productId");
        }
        if (!product.active()) {
            throw BusinessException.forField(ErrorCode.PRODUCT_ARCHIVED, "productId");
        }
        long id = ids.nextStockCountId();
        String canonical = "adjust|" + entry.productId() + "|" + entry.countedQty() + "|" + entry.reason() + "|"
                + Objects.toString(entry.comment(), "") + "|" + entry.expiryDate() + "|" + entry.unitCost();
        var replay = idempotency.register(user.storeId(), key, "STOCK_ADJUSTMENT", IdempotencyService.hash(canonical),
                DOC_TYPE, id, user.userId());
        if (replay.isPresent()) {
            return new Outcome(get(user, replay.get().documentId()), true);
        }
        var now = clock.now();
        StockCount count = StockCount.draft(id, user.storeId(), StockCountScope.QUICK, null, List.of(product), now,
                user.userId());
        // Учёт «на момент ввода» берётся под блокировкой в postLocked, поэтому строка не бывает «изменившейся»
        apply(user, count.getItems().getFirst(), entry, "", null, now);
        counts.saveAndFlush(count);
        postLocked(user, count, true);
        StockCountItem line = count.getItems().getFirst();
        audit.record(AuditEvent.of(user.storeId(), user.userId(), AuditEventTypes.STOCK_ADJUSTED)
                .entity("stock_count", id)
                .change(Map.of("productId", product.id(), "qtyOnHand", line.getQtyAtPosting().toPlainString()),
                        Map.of("number", count.getNumber(), "countedQty", line.getCountedQty().toPlainString(),
                                "reason", String.valueOf(line.getReason()))));
        return new Outcome(count, false);
    }

    private void postLocked(CurrentUser user, StockCount count, boolean confirmChanged) {
        LocalDate today = clock.today();
        List<StockCountItem> counted = count.getItems().stream().filter(StockCountItem::isCounted).toList();
        StockSession session = ledger.open(user.storeId(), user.userId(), today, new DocumentRef(DOC_TYPE, count.getId()),
                counted.stream().map(StockCountItem::getProductId).toList(), List.of(), true);
        // AC-ADJ-04: учёт изменился после ввода факта (продажа, приёмка, списание во время пересчёта)
        List<Map<String, Object>> changed = new ArrayList<>();
        for (StockCountItem item : counted) {
            BigDecimal now = session.qtyOnHand(item.getProductId());
            if (item.getExpectedQtyAtEntry() != null && item.getExpectedQtyAtEntry().compareTo(now) != 0) {
                Map<String, Object> line = new LinkedHashMap<>();
                line.put("productId", item.getProductId());
                line.put("productName", item.getProductName());
                line.put("expectedAtEntry", item.getExpectedQtyAtEntry().setScale(3).toPlainString());
                line.put("current", now.setScale(3).toPlainString());
                line.put("counted", item.getCountedQty().setScale(3).toPlainString());
                changed.add(line);
            }
        }
        if (!changed.isEmpty() && !confirmChanged) {
            throw new BusinessException(ErrorCode.COUNT_STALE, Map.of("lines", changed));
        }
        List<StockCountItem> all = count.getItems();
        for (StockCountItem item : counted) {
            String field = count.getScopeType() == StockCountScope.QUICK ? "" : "lines[" + all.indexOf(item) + "].";
            long productId = item.getProductId();
            BigDecimal book = session.qtyOnHand(productId);
            BigDecimal diff = item.getCountedQty().subtract(book);
            StockCountRules.requireReason(diff, item.getReason(), item.getComment(), field, productId);
            boolean wasChanged = item.getExpectedQtyAtEntry() != null && item.getExpectedQtyAtEntry().compareTo(book) != 0;
            BigDecimal avg = session.avgCost(productId);
            if (diff.signum() < 0) {
                item.post(book, avg == null ? BigDecimal.ZERO : avg, wasChanged);
                session.issueFefo(productId, diff.negate(), MovementType.ADJUSTMENT_MINUS, item.getId());
            } else if (diff.signum() > 0) {
                // FR-084: излишек без партии — новая партия-корректировка
                if (item.isTrackExpiry() && item.getNewBatchExpiryDate() == null) {
                    throw BusinessException.forField(ErrorCode.EXPIRY_REQUIRED, field + "expiryDate",
                            Map.of("productId", productId));
                }
                BigDecimal unitCost = StockCountRules.surplusUnitCost(avg, item.getOwnerUnitCost(), field, productId);
                item.post(book, unitCost, wasChanged);
                session.createBatch(productId, Batch.SOURCE_STOCK_COUNT, item.getId(), item.getNewBatchExpiryDate(), diff,
                        unitCost, MovementType.ADJUSTMENT_PLUS, item.getId());
            } else {
                item.post(book, avg == null ? BigDecimal.ZERO : avg, wasChanged);
            }
        }
        long number = sequence.next(user.storeId(), DocumentSequence.STOCK_COUNT);
        count.post(number, today, session.now(), user.userId());
        ledger.close(session);
        counts.saveAndFlush(count);
    }

    /** Разбор одной строки ввода: количество по единице, причина, комментарий, срок и цена излишка. */
    private void apply(CurrentUser user, StockCountItem item, Entry entry, String field, BigDecimal book,
                       java.time.Instant now) {
        BigDecimal counted = DecimalInput.quantity(entry.countedQty(), item.getUnit(), field + "countedQty");
        if (counted.signum() < 0 || counted.compareTo(MAX_QUANTITY) > 0) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, field + "countedQty");
        }
        String comment = WriteOffRules.comment(entry.reason() != null && entry.reason().requiresComment(), entry.comment(),
                field);
        if (!item.isTrackExpiry() && entry.expiryDate() != null) {
            throw BusinessException.forField(ErrorCode.EXPIRY_NOT_ALLOWED, field + "expiryDate");
        }
        BigDecimal unitCost = null;
        if (entry.unitCost() != null && !entry.unitCost().isBlank()) {
            // Себестоимость — чувствительное поле: вводит только OWNER (FR-084, ROLE_PERMISSIONS)
            if (!user.isOwner()) {
                throw BusinessException.forField(ErrorCode.FIELD_NOT_EDITABLE, field + "unitCost");
            }
            unitCost = DecimalInput.parse(entry.unitCost(), 4, 4, ErrorCode.VALIDATION_AMOUNT, field + "unitCost");
            if (unitCost.signum() < 0 || unitCost.compareTo(MAX_UNIT_COST) > 0) {
                throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, field + "unitCost");
            }
        }
        item.enter(counted, book, entry.reason(), comment, entry.expiryDate(), unitCost, now);
    }

}
