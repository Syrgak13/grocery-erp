package kg.groceryerp.purchases.application;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import kg.groceryerp.catalog.api.ProductCatalog;
import kg.groceryerp.catalog.api.ProductSnapshot;
import kg.groceryerp.purchases.api.PurchaseOrders;
import kg.groceryerp.purchases.domain.PurchaseOrder;
import kg.groceryerp.purchases.domain.PurchaseOrderItem;
import kg.groceryerp.purchases.domain.PurchaseOrderLine;
import kg.groceryerp.purchases.domain.PurchaseOrderStatus;
import kg.groceryerp.purchases.persistence.PurchaseOrderRepository;
import kg.groceryerp.shared.audit.AuditEvent;
import kg.groceryerp.shared.audit.AuditEventTypes;
import kg.groceryerp.shared.audit.AuditLog;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import kg.groceryerp.shared.money.DecimalInput;
import kg.groceryerp.shared.security.CurrentUser;
import kg.groceryerp.shared.sequence.DocumentSequence;
import kg.groceryerp.shared.time.BusinessClock;
import kg.groceryerp.suppliers.api.SupplierDirectory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Заказы поставщику (FR-057–FR-060, BR-150–BR-153). Только OWNER (ROLE_PERMISSIONS M20); приёмку по заказу
 * проводит {@link PurchaseService}. Заказ не меняет остатки и создаётся только действием пользователя (BR-178).
 */
@Service
public class PurchaseOrderService implements PurchaseOrders {

    static final int MAX_LINES = 200;
    static final int MAX_COMMENT = 500;
    static final BigDecimal MAX_QUANTITY = new BigDecimal("999999");
    /** Ожидаемая дата не дальше года вперёд и не раньше года назад — защита от опечаток в годе. */
    static final int MAX_DATE_SHIFT_DAYS = 366;

    /** Черновик из запроса: числа строками (CLAUDE.md, правило 1). */
    public record Draft(Long supplierId, LocalDate expectedDate, String comment, List<Line> lines) {

        public record Line(Long productId, String quantity) {
        }
    }

    /** Открытый заказ для списка ожидаемых поставок (FR-059): просрочка в днях по BR-152. */
    public record Expected(PurchaseOrder order, int overdueDays, boolean ignored) {
    }

    private final PurchaseOrderRepository orders;
    private final ProductCatalog catalog;
    private final SupplierDirectory suppliers;
    private final DocumentSequence sequence;
    private final AuditLog audit;
    private final BusinessClock clock;
    private final kg.groceryerp.suppliers.api.ProductSuppliers productSuppliers;
    private final kg.groceryerp.stores.api.StoreDirectory stores;

    /** Строка формы приёмки по заказу: ожидаемое количество и последняя цена пары товар–поставщик. */
    public record ReceiptLine(ProductSnapshot product, BigDecimal quantity, BigDecimal lastPrice) {
    }

    public record ReceiptTemplate(PurchaseOrder order, List<ReceiptLine> lines) {
    }

    public PurchaseOrderService(PurchaseOrderRepository orders, ProductCatalog catalog, SupplierDirectory suppliers,
                                DocumentSequence sequence, AuditLog audit, BusinessClock clock,
                                kg.groceryerp.suppliers.api.ProductSuppliers productSuppliers,
                                kg.groceryerp.stores.api.StoreDirectory stores) {
        this.productSuppliers = productSuppliers;
        this.stores = stores;
        this.orders = orders;
        this.catalog = catalog;
        this.suppliers = suppliers;
        this.sequence = sequence;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Page<PurchaseOrder> list(CurrentUser user, PurchaseOrderStatus status, Long supplierId, int page, int size) {
        Page<PurchaseOrder> result = orders.search(user.storeId(), status, supplierId, PageRequest.of(page, size));
        result.forEach(o -> o.getItems().size());
        return result;
    }

    @Transactional(readOnly = true)
    public PurchaseOrder get(CurrentUser user, long id) {
        PurchaseOrder order = load(user.storeId(), id);
        order.getItems().size();
        return order;
    }

    @Transactional
    public PurchaseOrder create(CurrentUser user, Draft draft) {
        long supplierId = checkSupplier(user.storeId(), draft.supplierId());
        LocalDate expected = checkDate(draft.expectedDate(), false);
        List<PurchaseOrderLine> lines = lines(user.storeId(), draft.lines());
        Instant now = clock.now();
        PurchaseOrder order = PurchaseOrder.draft(user.storeId(),
                sequence.next(user.storeId(), DocumentSequence.PURCHASE_ORDER), user.userId(), now);
        order.edit(supplierId, expected, comment(draft.comment()), lines, now);
        return orders.saveAndFlush(order);
    }

    @Transactional
    public PurchaseOrder update(CurrentUser user, long id, Draft draft, long version) {
        PurchaseOrder order = load(user.storeId(), id);
        order.requireDraft();
        if (order.getVersion() != version) {
            throw new BusinessException(ErrorCode.VERSION_CONFLICT);
        }
        order.edit(checkSupplier(user.storeId(), draft.supplierId()), checkDate(draft.expectedDate(), false),
                comment(draft.comment()), lines(user.storeId(), draft.lines()), clock.now());
        return orders.saveAndFlush(order);
    }

    /** DRAFT → ORDERED (FR-057). */
    @Transactional
    public PurchaseOrder order(CurrentUser user, long id, LocalDate expectedDate) {
        PurchaseOrder order = lock(user.storeId(), id);
        checkSupplier(user.storeId(), order.getSupplierId());
        order.order(checkDate(expectedDate, true), user.userId(), clock.now());
        orders.saveAndFlush(order);
        record(user, order, "DRAFT", Map.of("status", "ORDERED", "expectedDate", order.getExpectedDate().toString()));
        return get(user, id);
    }

    /** Новая ожидаемая дата открытого заказа (BR-152). */
    @Transactional
    public PurchaseOrder reschedule(CurrentUser user, long id, LocalDate expectedDate) {
        PurchaseOrder order = lock(user.storeId(), id);
        String before = String.valueOf(order.getExpectedDate());
        order.reschedule(checkDate(expectedDate, true), clock.now());
        orders.saveAndFlush(order);
        audit.record(AuditEvent.of(user.storeId(), user.userId(), AuditEventTypes.PURCHASE_ORDER_CHANGED)
                .entity("purchase_order", id)
                .change(Map.of("expectedDate", before), Map.of("expectedDate", order.getExpectedDate().toString())));
        return get(user, id);
    }

    /** Отмена черновика или непринятого остатка (BR-153). */
    @Transactional
    public PurchaseOrder cancel(CurrentUser user, long id) {
        PurchaseOrder order = lock(user.storeId(), id);
        String before = order.getStatus().name();
        order.cancel(user.userId(), clock.now());
        orders.saveAndFlush(order);
        record(user, order, before, Map.of("status", "CANCELLED"));
        return get(user, id);
    }

    /** Ожидаемые поставки (FR-059, AC-PUR-09): открытые заказы, просроченные отмечены. */
    @Transactional(readOnly = true)
    public List<Expected> expected(CurrentUser user) {
        int ignoreAfterDays = stores.replenishmentRules(user.storeId()).overdueOrderIgnoreDays();
        LocalDate today = clock.today();
        List<Expected> result = new ArrayList<>();
        for (PurchaseOrder order : orders.open(user.storeId())) {
            order.getItems().size();
            int overdue = order.overdueDays(today);
            result.add(new Expected(order, overdue, overdue > ignoreAfterDays));
        }
        return result;
    }

    public LocalDate today() {
        return clock.today();
    }

    @Transactional(readOnly = true)
    public Map<Long, String> supplierNames(CurrentUser user, List<Long> supplierIds) {
        Map<Long, String> names = new HashMap<>();
        suppliers.findAll(user.storeId(), supplierIds).forEach((id, ref) -> names.put(id, ref.name()));
        return names;
    }

    @Transactional(readOnly = true)
    public Map<Long, ProductSnapshot> products(CurrentUser user, List<PurchaseOrder> list) {
        Set<Long> ids = new HashSet<>();
        list.forEach(o -> o.getItems().forEach(i -> ids.add(i.getProductId())));
        return catalog.snapshots(user.storeId(), ids);
    }

    /** Строки для формы приёмки по открытому заказу (FR-058): непринятый остаток каждой строки. */
    @Transactional(readOnly = true)
    public ReceiptTemplate receiptTemplate(CurrentUser user, long id) {
        PurchaseOrder order = openOrder(user.storeId(), id);
        Map<Long, ProductSnapshot> products = products(user, List.of(order));
        Map<Long, BigDecimal> prices = new HashMap<>();
        for (var link : productSuppliers.links(user.storeId())) {
            if (link.supplierId() == order.getSupplierId() && link.lastPurchasePrice() != null) {
                prices.put(link.productId(), link.lastPurchasePrice());
            }
        }
        List<ReceiptLine> lines = new ArrayList<>();
        for (PurchaseOrderItem item : order.getItems()) {
            ProductSnapshot product = products.get(item.getProductId());
            if (item.remaining().signum() > 0 && product != null && product.active()) {
                lines.add(new ReceiptLine(product, item.remaining(), prices.get(item.getProductId())));
            }
        }
        return new ReceiptTemplate(order, lines);
    }

    // ------------------------------------------------------------------ для приёмки и пополнения

    /**
     * Проведение или отмена приёмки по заказу: количества по товарам прибавляются к принятому (отмена — со знаком
     * минус). Заказ блокируется до конца транзакции, поэтому две приёмки одного заказа не теряют количества.
     *
     * @return id строк заказа по товарам
     */
    @Transactional
    public Map<Long, Long> applyReceipt(long storeId, long orderId, Map<Long, BigDecimal> quantityByProduct,
                                        boolean requireOpen) {
        PurchaseOrder order = lock(storeId, orderId);
        if (requireOpen && !order.getStatus().open()) {
            throw new BusinessException(ErrorCode.PURCHASE_ORDER_NOT_OPEN);
        }
        Map<Long, Long> lines = order.receive(quantityByProduct, clock.now());
        orders.saveAndFlush(order);
        return lines;
    }

    @Override
    @Transactional(readOnly = true)
    public List<OpenLine> openLines(long storeId) {
        List<OpenLine> result = new ArrayList<>();
        for (PurchaseOrder order : orders.open(storeId)) {
            for (PurchaseOrderItem item : order.getItems()) {
                if (item.remaining().signum() > 0) {
                    result.add(new OpenLine(order.getId(), order.getNumber(), order.getSupplierId(),
                            item.getProductId(), order.getExpectedDate(), item.remaining()));
                }
            }
        }
        return result;
    }

    @Override
    @Transactional
    public long createDraft(long storeId, long userId, long supplierId, LocalDate expectedDate, List<DraftLine> lines) {
        checkSupplier(storeId, supplierId);
        if (lines.isEmpty() || lines.size() > MAX_LINES) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "lines", Map.of("max", MAX_LINES));
        }
        Map<Long, ProductSnapshot> products = catalog.snapshots(storeId,
                lines.stream().map(DraftLine::productId).toList());
        List<PurchaseOrderLine> checked = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        for (int i = 0; i < lines.size(); i++) {
            DraftLine line = lines.get(i);
            String field = "lines[" + i + "].";
            requireProduct(products.get(line.productId()), field);
            if (!seen.add(line.productId())) {
                throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, field + "productId");
            }
            checkQuantity(line.quantity(), field);
            checked.add(new PurchaseOrderLine(line.productId(), line.quantity(), line.recommendedQty(),
                    line.explanation()));
        }
        Instant now = clock.now();
        PurchaseOrder order = PurchaseOrder.draft(storeId, sequence.next(storeId, DocumentSequence.PURCHASE_ORDER),
                userId, now);
        order.edit(supplierId, checkDate(expectedDate, false), null, checked, now);
        return orders.saveAndFlush(order).getId();
    }

    /** Номер заказа магазина (для карточки приёмки). */
    @Transactional(readOnly = true)
    public Long number(long storeId, long orderId) {
        return orders.findInStore(storeId, orderId).map(PurchaseOrder::getNumber).orElse(null);
    }

    /** Заказ магазина, открытый для приёмки; иначе NOT_FOUND или PURCHASE_ORDER_NOT_OPEN. */
    @Transactional(readOnly = true)
    public PurchaseOrder openOrder(long storeId, long orderId) {
        PurchaseOrder order = load(storeId, orderId);
        if (!order.getStatus().open()) {
            throw new BusinessException(ErrorCode.PURCHASE_ORDER_NOT_OPEN);
        }
        order.getItems().size();
        return order;
    }

    // ------------------------------------------------------------------ проверки

    private long checkSupplier(long storeId, Long supplierId) {
        if (supplierId == null) {
            throw BusinessException.forField(ErrorCode.VALIDATION_REQUIRED, "supplierId");
        }
        var supplier = suppliers.find(storeId, supplierId)
                .orElseThrow(() -> BusinessException.forField(ErrorCode.NOT_FOUND, "supplierId"));
        if (!supplier.active()) {
            throw BusinessException.forField(ErrorCode.SUPPLIER_ARCHIVED, "supplierId");
        }
        return supplierId;
    }

    private LocalDate checkDate(LocalDate date, boolean required) {
        if (date == null) {
            if (required) {
                throw BusinessException.forField(ErrorCode.VALIDATION_REQUIRED, "expectedDate");
            }
            return null;
        }
        LocalDate today = clock.today();
        if (date.isBefore(today.minusDays(MAX_DATE_SHIFT_DAYS)) || date.isAfter(today.plusDays(MAX_DATE_SHIFT_DAYS))) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "expectedDate");
        }
        return date;
    }

    private static String comment(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.strip();
        if (trimmed.length() > MAX_COMMENT) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "comment", Map.of("max", MAX_COMMENT));
        }
        return trimmed;
    }

    private List<PurchaseOrderLine> lines(long storeId, List<Draft.Line> input) {
        List<Draft.Line> lines = input == null ? List.of() : input;
        if (lines.size() > MAX_LINES) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "lines", Map.of("max", MAX_LINES));
        }
        Map<Long, ProductSnapshot> products = catalog.snapshots(storeId,
                lines.stream().filter(Objects::nonNull).map(Draft.Line::productId).filter(Objects::nonNull).toList());
        List<PurchaseOrderLine> result = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        for (int i = 0; i < lines.size(); i++) {
            Draft.Line line = lines.get(i);
            String field = "lines[" + i + "].";
            if (line == null || line.productId() == null) {
                throw BusinessException.forField(ErrorCode.VALIDATION_REQUIRED, field + "productId");
            }
            ProductSnapshot product = products.get(line.productId());
            requireProduct(product, field);
            if (!seen.add(line.productId())) {
                throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, field + "productId");
            }
            BigDecimal quantity = DecimalInput.quantity(line.quantity(), product.unit(), field + "quantity");
            checkQuantity(quantity, field);
            result.add(new PurchaseOrderLine(product.id(), quantity, null, null));
        }
        return result;
    }

    private static void requireProduct(ProductSnapshot product, String field) {
        if (product == null) {
            throw BusinessException.forField(ErrorCode.NOT_FOUND, field + "productId");
        }
        if (!product.active()) {
            throw BusinessException.forField(ErrorCode.PRODUCT_ARCHIVED, field + "productId");
        }
    }

    private static void checkQuantity(BigDecimal quantity, String field) {
        if (quantity == null || quantity.signum() <= 0 || quantity.compareTo(MAX_QUANTITY) > 0) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, field + "quantity");
        }
    }

    private void record(CurrentUser user, PurchaseOrder order, String before, Map<String, Object> after) {
        audit.record(AuditEvent.of(user.storeId(), user.userId(), AuditEventTypes.PURCHASE_ORDER_CHANGED)
                .entity("purchase_order", order.getId())
                .change(Map.of("status", before, "number", order.getNumber()), after));
    }

    private PurchaseOrder load(long storeId, long id) {
        return orders.findInStore(storeId, id).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }

    private PurchaseOrder lock(long storeId, long id) {
        if (!orders.existsInStore(storeId, id)) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        return orders.lockInStore(storeId, id).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }
}
