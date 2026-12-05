package kg.groceryerp.purchases.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import kg.groceryerp.catalog.api.ProductCatalog;
import kg.groceryerp.catalog.api.ProductSnapshot;
import kg.groceryerp.inventory.api.StockReceiving;
import kg.groceryerp.inventory.api.StockReceiving.DocumentRef;
import kg.groceryerp.inventory.api.StockReceiving.ReceiptLine;
import kg.groceryerp.purchases.domain.PaymentStatus;
import kg.groceryerp.purchases.domain.Purchase;
import kg.groceryerp.purchases.domain.PurchaseItem;
import kg.groceryerp.purchases.domain.PurchaseLine;
import kg.groceryerp.purchases.domain.PurchaseStatus;
import kg.groceryerp.purchases.domain.ReceiptChecks;
import kg.groceryerp.purchases.persistence.PurchaseRepository;
import kg.groceryerp.shared.audit.AuditEvent;
import kg.groceryerp.shared.audit.AuditEventTypes;
import kg.groceryerp.shared.audit.AuditLog;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import kg.groceryerp.shared.idempotency.IdempotencyService;
import kg.groceryerp.shared.security.CurrentUser;
import kg.groceryerp.shared.sequence.DocumentSequence;
import kg.groceryerp.shared.time.BusinessClock;
import kg.groceryerp.shared.time.ReportPeriod;
import kg.groceryerp.suppliers.api.SupplierDirectory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Приёмка товара (FR-051–FR-056, ALGORITHMS §5.1). STAFF с правом {@code purchase.receive} видит и меняет
 * только свои документы (AC-PUR-10): чужой документ для него просто не существует (404).
 */
@Service
public class PurchaseService {

    public static final String DOC_TYPE = "PURCHASE";
    static final int MAX_LINES = 200;
    static final BigDecimal MAX_UNIT_COST = new BigDecimal("1000000");
    static final BigDecimal MAX_QUANTITY = new BigDecimal("999999");

    /** Результат проведения или отмены: {@code replayed} — ответ на повтор с тем же ключом (BR-051). */
    public record Outcome(Purchase purchase, boolean replayed) {
    }

    private final PurchaseRepository purchases;
    private final ProductCatalog catalog;
    private final SupplierDirectory suppliers;
    private final StockReceiving stock;
    private final IdempotencyService idempotency;
    private final DocumentSequence sequence;
    private final AuditLog audit;
    private final BusinessClock clock;
    private final PurchaseOrderService orders;
    private final kg.groceryerp.suppliers.api.ProductSuppliers productSuppliers;

    public PurchaseService(PurchaseRepository purchases, ProductCatalog catalog, SupplierDirectory suppliers,
                           StockReceiving stock, IdempotencyService idempotency, DocumentSequence sequence, AuditLog audit,
                           BusinessClock clock, PurchaseOrderService orders,
                           kg.groceryerp.suppliers.api.ProductSuppliers productSuppliers) {
        this.orders = orders;
        this.productSuppliers = productSuppliers;
        this.purchases = purchases;
        this.catalog = catalog;
        this.suppliers = suppliers;
        this.stock = stock;
        this.idempotency = idempotency;
        this.sequence = sequence;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Page<Purchase> list(CurrentUser user, PurchaseStatus status, int page, int size) {
        Page<Purchase> result = purchases.search(user.storeId(), authorFilter(user), status, PageRequest.of(page, size));
        // Число строк нужно списку; строки всей страницы грузятся одним запросом (@BatchSize)
        result.forEach(p -> p.getItems().size());
        return result;
    }

    @Transactional(readOnly = true)
    public Purchase get(CurrentUser user, long id) {
        Purchase purchase = load(user, id);
        purchase.getItems().size();
        return purchase;
    }

    @Transactional
    public Purchase create(CurrentUser user, PurchaseDraft draft) {
        Instant now = clock.now();
        Purchase purchase = Purchase.draft(user.storeId(), user.userId(), now);
        Long supplierId = draft.supplierId();
        if (draft.purchaseOrderId() != null) {
            // FR-058: приёмка по заказу — только по открытому заказу и от его поставщика
            var order = orders.openOrder(user.storeId(), draft.purchaseOrderId());
            supplierId = orderSupplier(order.getSupplierId(), supplierId);
            purchase.linkOrder(order.getId());
        }
        purchase.edit(checkSupplier(user.storeId(), supplierId), invoiceNumber(draft.invoiceNumber()),
                draft.invoiceDate(), lines(user.storeId(), draft.lines()), now);
        return purchases.saveAndFlush(purchase);
    }

    @Transactional
    public Purchase update(CurrentUser user, long id, PurchaseDraft draft, long version) {
        Purchase purchase = load(user, id);
        purchase.requireDraft();
        if (purchase.getVersion() != version) {
            throw new BusinessException(ErrorCode.VERSION_CONFLICT);
        }
        Long supplierId = draft.supplierId();
        if (purchase.getPurchaseOrderId() != null) {
            supplierId = orderSupplier(orders.get(user, purchase.getPurchaseOrderId()).getSupplierId(), supplierId);
        }
        purchase.edit(checkSupplier(user.storeId(), supplierId), invoiceNumber(draft.invoiceNumber()),
                draft.invoiceDate(), lines(user.storeId(), draft.lines()), clock.now());
        return purchases.saveAndFlush(purchase);
    }

    @Transactional
    public void delete(CurrentUser user, long id) {
        Purchase purchase = load(user, id);
        purchase.requireDraft();
        purchases.delete(purchase);
    }

    /**
     * Проведение (FR-052): ключ идемпотентности → блокировка документа → проверки → партии, движения,
     * средняя → номер → аудит. Всё в одной транзакции; любая ошибка откатывает и ключ (ALGORITHMS §8.1).
     */
    @Transactional
    public Outcome post(CurrentUser user, long id, UUID key, boolean confirmZeroCost, boolean confirmSuspiciousExpiry) {
        requireExists(user, id);
        byte[] hash = IdempotencyService.hash("post|" + id + "|" + confirmZeroCost + "|" + confirmSuspiciousExpiry);
        var replay = idempotency.register(user.storeId(), key, "PURCHASE_POST", hash, DOC_TYPE, id, user.userId());
        if (replay.isPresent()) {
            return new Outcome(get(user, replay.get().documentId()), true);
        }
        Purchase purchase = purchases.lockInStore(user.storeId(), id, authorFilter(user))
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        purchase.requireDraft();
        if (purchase.getItems().isEmpty()) {
            throw BusinessException.forField(ErrorCode.VALIDATION_REQUIRED, "lines");
        }
        if (purchase.getSupplierId() != null) {
            checkSupplier(user.storeId(), purchase.getSupplierId());
        }
        LocalDate today = clock.today();
        Map<Long, ProductSnapshot> products = catalog.snapshots(user.storeId(),
                purchase.getItems().stream().map(PurchaseItem::getProductId).toList());
        List<ReceiptChecks.Warning> warnings = new ArrayList<>();
        List<ReceiptLine> lines = new ArrayList<>();
        for (int i = 0; i < purchase.getItems().size(); i++) {
            PurchaseItem item = purchase.getItems().get(i);
            String field = "lines[" + i + "].";
            ProductSnapshot product = products.get(item.getProductId());
            if (product == null || !product.active()) {
                throw BusinessException.forField(ErrorCode.PRODUCT_ARCHIVED, field + "productId");
            }
            ReceiptChecks.requireExpiryRule(product.trackExpiry(), item.getExpiryDate(), field + "expiryDate");
            ReceiptChecks.rejectExpired(item.getExpiryDate(), today, field + "expiryDate");
            if (ReceiptChecks.isSuspicious(item.getExpiryDate(), product.shelfLifeDays(), today)) {
                warnings.add(new ReceiptChecks.Warning(i, ReceiptChecks.EXPIRY_SUSPICIOUS));
            }
            if (ReceiptChecks.isZeroCost(item.getUnitCost())) {
                warnings.add(new ReceiptChecks.Warning(i, ReceiptChecks.ZERO_COST));
            }
            lines.add(new ReceiptLine(item.getId(), item.getProductId(), item.getQuantity(), item.getUnitCost(),
                    item.getExpiryDate(), item.getProductionDate()));
        }
        ReceiptChecks.requireConfirmations(warnings, confirmZeroCost, confirmSuspiciousExpiry);
        if (purchase.getPurchaseOrderId() != null) {
            // Заказ блокируется до остатков и партий (ALGORITHMS §7): две приёмки одного заказа не теряют количества
            Map<Long, Long> orderLines = orders.applyReceipt(user.storeId(), purchase.getPurchaseOrderId(),
                    quantities(purchase, BigDecimal.ONE), true);
            purchase.getItems().forEach(item -> item.linkOrderItem(orderLines.get(item.getProductId())));
        }

        var received = stock.receive(user.storeId(), user.userId(), new DocumentRef(DOC_TYPE, id), today, lines);
        Map<Long, Long> batchByItem = new HashMap<>();
        received.forEach(batch -> batchByItem.put(batch.lineId(), batch.batchId()));
        long number = sequence.next(user.storeId(), DocumentSequence.PURCHASE);
        purchase.post(number, batchByItem, today, user.userId(), clock.now());
        purchases.saveAndFlush(purchase);
        if (purchase.getSupplierId() != null) {
            // FR-044: последняя закупочная цена пары товар–поставщик (последняя строка товара в документе)
            for (PurchaseItem item : purchase.getItems()) {
                productSuppliers.recordPurchase(user.storeId(), item.getProductId(), purchase.getSupplierId(),
                        item.getUnitCost(), purchase.getPostedAt());
            }
        }
        audit.record(AuditEvent.of(user.storeId(), user.userId(), AuditEventTypes.PURCHASE_POSTED)
                .entity("purchase", id)
                .change(null, Map.of("number", number, "lines", lines.size(),
                        "totalAmount", purchase.total().toPlainString())));
        return new Outcome(purchase, false);
    }

    /** Отмена проведённой приёмки сторнирующими движениями, только OWNER (FR-054, AC-PUR-06). */
    @Transactional
    public Outcome cancel(CurrentUser user, long id, UUID key) {
        requireExists(user, id);
        var replay = idempotency.register(user.storeId(), key, "PURCHASE_CANCEL",
                IdempotencyService.hash("cancel|" + id), DOC_TYPE, id, user.userId());
        if (replay.isPresent()) {
            return new Outcome(get(user, replay.get().documentId()), true);
        }
        Purchase purchase = purchases.lockInStore(user.storeId(), id, null)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        if (purchase.getStatus() != PurchaseStatus.POSTED) {
            throw new BusinessException(ErrorCode.DOCUMENT_NOT_POSTED);
        }
        List<Long> batchIds = purchase.getItems().stream().map(PurchaseItem::getBatchId).toList();
        if (purchase.getPurchaseOrderId() != null) {
            // Отмена приёмки возвращает количество в ожидаемое по заказу (BR-153)
            orders.applyReceipt(user.storeId(), purchase.getPurchaseOrderId(),
                    quantities(purchase, BigDecimal.ONE.negate()), false);
        }
        stock.reverseReceipt(user.storeId(), user.userId(), new DocumentRef(DOC_TYPE, id), clock.today(), batchIds);
        purchase.cancel(user.userId(), clock.now());
        purchases.saveAndFlush(purchase);
        audit.record(AuditEvent.of(user.storeId(), user.userId(), AuditEventTypes.DOCUMENT_CANCELLED)
                .entity("purchase", id)
                .change(Map.of("status", "POSTED"), Map.of("status", "CANCELLED", "number", purchase.getNumber())));
        return new Outcome(purchase, false);
    }

    /** FR-046: отметка оплаты проведённой приёмки, только OWNER; изменение пишется в аудит. */
    @Transactional
    public void changePayment(CurrentUser user, long id, PaymentStatus status) {
        if (status == null) {
            throw BusinessException.forField(ErrorCode.VALIDATION_REQUIRED, "status");
        }
        Purchase purchase = purchases.lockInStore(user.storeId(), id, null)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        var before = purchase.getPaymentStatus();
        if (purchase.changePayment(status, user.userId(), clock.now())) {
            purchases.saveAndFlush(purchase);
            audit.record(AuditEvent.of(user.storeId(), user.userId(), AuditEventTypes.PURCHASE_PAYMENT_CHANGED)
                    .entity("purchase", id)
                    .change(Map.of("paymentStatus", before.name()), Map.of("paymentStatus", status.name())));
        }
    }

    /** История закупок у поставщика за период (FR-045) и неоплаченное за всё время (FR-046, AC-SUP-06, 07). */
    public record SupplierHistory(long supplierId, String supplierName, ReportPeriod period,
                                  List<Purchase> purchases, BigDecimal total, BigDecimal unpaidTotal, int unpaidCount) {
    }

    @Transactional(readOnly = true)
    public SupplierHistory supplierHistory(CurrentUser user, long supplierId, LocalDate from, LocalDate to) {
        var supplier = suppliers.find(user.storeId(), supplierId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        var period = ReportPeriod.resolve(from, to, clock.today());
        List<Purchase> list = purchases.postedBySupplier(user.storeId(), supplierId, period.from(), period.to());
        BigDecimal total = list.stream().map(Purchase::total).reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
        List<Purchase> unpaid = purchases.unpaidBySupplier(user.storeId(), supplierId);
        BigDecimal unpaidTotal = unpaid.stream().map(Purchase::total).reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
        return new SupplierHistory(supplierId, supplier.name(), period, list, total, unpaidTotal, unpaid.size());
    }

    @Transactional(readOnly = true)
    public Map<Long, Long> batchNumbers(CurrentUser user, Purchase purchase) {
        List<Long> ids = purchase.getItems().stream().map(PurchaseItem::getBatchId).filter(java.util.Objects::nonNull).toList();
        return stock.batchNumbers(user.storeId(), ids);
    }

    @Transactional(readOnly = true)
    public Map<Long, String> supplierNames(CurrentUser user, List<Long> supplierIds) {
        Map<Long, String> names = new HashMap<>();
        suppliers.findAll(user.storeId(), supplierIds).forEach((id, ref) -> names.put(id, ref.name()));
        return names;
    }

    @Transactional(readOnly = true)
    public Long orderNumber(CurrentUser user, Purchase purchase) {
        if (purchase.getPurchaseOrderId() == null) {
            return null;
        }
        return orders.number(user.storeId(), purchase.getPurchaseOrderId());
    }

    /** Количество по товарам документа (со знаком). */
    private static Map<Long, BigDecimal> quantities(Purchase purchase, BigDecimal sign) {
        Map<Long, BigDecimal> result = new HashMap<>();
        for (PurchaseItem item : purchase.getItems()) {
            result.merge(item.getProductId(), item.getQuantity().multiply(sign), BigDecimal::add);
        }
        return result;
    }

    private static Long orderSupplier(long orderSupplierId, Long requested) {
        if (requested != null && requested != orderSupplierId) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "supplierId");
        }
        return orderSupplierId;
    }

    private Long checkSupplier(long storeId, Long supplierId) {
        if (supplierId == null) {
            return null;
        }
        var supplier = suppliers.find(storeId, supplierId)
                .orElseThrow(() -> BusinessException.forField(ErrorCode.NOT_FOUND, "supplierId"));
        // FR-042, AC-SUP-05: архивного поставщика нельзя выбрать в новой приёмке
        if (!supplier.active()) {
            throw BusinessException.forField(ErrorCode.SUPPLIER_ARCHIVED, "supplierId");
        }
        return supplierId;
    }

    private static String invoiceNumber(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.strip();
        if (trimmed.length() > 50) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "invoiceNumber");
        }
        return trimmed;
    }

    /** Проверка строк черновика (API.md §5.5): количество по правилам единицы, цена 0–1 000 000, сроки. */
    private List<PurchaseLine> lines(long storeId, List<PurchaseDraft.Line> input) {
        List<PurchaseDraft.Line> lines = input == null ? List.of() : input;
        if (lines.size() > MAX_LINES) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "lines", Map.of("max", MAX_LINES));
        }
        List<Long> productIds = lines.stream().map(PurchaseDraft.Line::productId).filter(java.util.Objects::nonNull).toList();
        Map<Long, ProductSnapshot> products = catalog.snapshots(storeId, productIds);
        List<PurchaseLine> result = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            PurchaseDraft.Line line = lines.get(i);
            String field = "lines[" + i + "].";
            if (line == null || line.productId() == null) {
                throw BusinessException.forField(ErrorCode.VALIDATION_REQUIRED, field + "productId");
            }
            ProductSnapshot product = products.get(line.productId());
            if (product == null) {
                throw BusinessException.forField(ErrorCode.NOT_FOUND, field + "productId");
            }
            if (!product.active()) {
                throw BusinessException.forField(ErrorCode.PRODUCT_ARCHIVED, field + "productId");
            }
            int quantityScale = "PCS".equals(product.unit()) ? 0 : 3;
            BigDecimal quantity = decimal(line.quantity(), quantityScale, 3, ErrorCode.VALIDATION_QUANTITY_SCALE,
                    field + "quantity");
            if (quantity.signum() <= 0 || quantity.compareTo(MAX_QUANTITY) > 0) {
                throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, field + "quantity");
            }
            BigDecimal unitCost = decimal(line.unitCost(), 4, 4, ErrorCode.VALIDATION_AMOUNT, field + "unitCost");
            if (unitCost.signum() < 0 || unitCost.compareTo(MAX_UNIT_COST) > 0) {
                throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, field + "unitCost");
            }
            ReceiptChecks.requireExpiryRule(product.trackExpiry(), line.expiryDate(), field + "expiryDate");
            if (line.productionDate() != null && line.expiryDate() != null
                    && line.productionDate().isAfter(line.expiryDate())) {
                throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, field + "productionDate");
            }
            BigDecimal amount = quantity.multiply(unitCost).setScale(2, RoundingMode.HALF_UP);
            result.add(new PurchaseLine(product.id(), product.name(), product.unit(), quantity, unitCost, amount,
                    line.expiryDate(), line.productionDate()));
        }
        return result;
    }

    /** Строгий разбор числа из строки: без экспоненты и без лишних знаков, иначе ошибка у поля. */
    static BigDecimal decimal(String text, int maxScale, int storeScale, ErrorCode error, String field) {
        return kg.groceryerp.shared.money.DecimalInput.parse(text, maxScale, storeScale, error, field);
    }

    private void requireExists(CurrentUser user, long id) {
        if (!purchases.existsInStore(user.storeId(), id, authorFilter(user))) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
    }

    private Purchase load(CurrentUser user, long id) {
        return purchases.findInStore(user.storeId(), id, authorFilter(user))
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }

    private static Long authorFilter(CurrentUser user) {
        return user.isOwner() ? null : user.userId();
    }
}
