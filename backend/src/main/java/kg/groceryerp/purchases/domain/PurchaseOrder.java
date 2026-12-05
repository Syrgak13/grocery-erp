package kg.groceryerp.purchases.domain;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import org.hibernate.annotations.BatchSize;

/**
 * Заказ поставщику (FR-057–FR-059, BR-150–BR-153): черновик → «Заказано» с ожидаемой датой → частично принят →
 * принят. Отмена закрывает непринятый остаток. Остатки склада заказ не меняет — только приёмка.
 */
@Entity
@Table(name = "purchase_order")
public class PurchaseOrder {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false)
    private long storeId;

    @Column(nullable = false, updatable = false)
    private long number;

    @Column(nullable = false)
    private long supplierId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PurchaseOrderStatus status;

    private LocalDate expectedDate;
    private String comment;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false, updatable = false)
    private long createdBy;

    @Column(nullable = false)
    private Instant updatedAt;

    private Instant orderedAt;
    private Long orderedBy;
    private Instant closedAt;
    private Long closedBy;

    @Version
    private long version;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("lineNo")
    @BatchSize(size = 100)
    private List<PurchaseOrderItem> items = new ArrayList<>();

    protected PurchaseOrder() {
    }

    public static PurchaseOrder draft(long storeId, long number, long userId, Instant now) {
        PurchaseOrder order = new PurchaseOrder();
        order.storeId = storeId;
        order.number = number;
        order.status = PurchaseOrderStatus.DRAFT;
        order.createdAt = now;
        order.createdBy = userId;
        order.updatedAt = now;
        return order;
    }

    /**
     * Заполнить черновик. Строки заменяются целиком; у товара, который уже был в черновике, сохраняется снимок
     * рекомендации (FR-194), если новая строка его не несёт.
     */
    public void edit(long supplierId, LocalDate expectedDate, String comment, List<PurchaseOrderLine> lines, Instant now) {
        requireDraft();
        Map<Long, PurchaseOrderItem> previous = new HashMap<>();
        items.forEach(item -> previous.put(item.getProductId(), item));
        this.supplierId = supplierId;
        this.expectedDate = expectedDate;
        this.comment = comment;
        items.clear();
        for (int i = 0; i < lines.size(); i++) {
            PurchaseOrderLine line = lines.get(i);
            PurchaseOrderItem before = previous.get(line.productId());
            if (line.recommendedQty() == null && before != null && before.getRecommendedQty() != null) {
                line = new PurchaseOrderLine(line.productId(), line.quantity(), before.getRecommendedQty(),
                        before.getExplanation());
            }
            items.add(PurchaseOrderItem.of(this, i + 1, line));
        }
        this.updatedAt = now;
    }

    /** DRAFT → ORDERED (FR-057): нужна ожидаемая дата и хотя бы одна строка. */
    public void order(LocalDate expectedDate, long userId, Instant now) {
        requireDraft();
        if (items.isEmpty()) {
            throw BusinessException.forField(ErrorCode.VALIDATION_REQUIRED, "lines");
        }
        this.expectedDate = expectedDate;
        this.status = PurchaseOrderStatus.ORDERED;
        this.orderedAt = now;
        this.orderedBy = userId;
        this.updatedAt = now;
    }

    /** Новая ожидаемая дата открытого заказа (BR-152: просроченный снова учитывается после смены даты). */
    public void reschedule(LocalDate expectedDate, Instant now) {
        if (!status.open()) {
            throw new BusinessException(ErrorCode.PURCHASE_ORDER_NOT_OPEN);
        }
        this.expectedDate = expectedDate;
        this.updatedAt = now;
    }

    /** Отмена (BR-153): черновик целиком или непринятый остаток открытого заказа. */
    public void cancel(long userId, Instant now) {
        if (status != PurchaseOrderStatus.DRAFT && !status.open()) {
            throw new BusinessException(ErrorCode.PURCHASE_ORDER_NOT_OPEN);
        }
        items.forEach(PurchaseOrderItem::cancelRemaining);
        this.status = PurchaseOrderStatus.CANCELLED;
        this.closedAt = now;
        this.closedBy = userId;
        this.updatedAt = now;
    }

    /**
     * Проведена приёмка по заказу (FR-058) или отменена (отрицательные количества): количества по товарам
     * прибавляются к принятому, статус пересчитывается. Закрытый (отменённый) заказ меняет только количества.
     *
     * @return id строк заказа по товарам, которые есть в заказе
     */
    public Map<Long, Long> receive(Map<Long, BigDecimal> quantityByProduct, Instant now) {
        Map<Long, Long> lineByProduct = new HashMap<>();
        for (PurchaseOrderItem item : items) {
            BigDecimal quantity = quantityByProduct.get(item.getProductId());
            if (quantity != null) {
                item.receive(quantity);
                lineByProduct.put(item.getProductId(), item.getId());
            }
        }
        if (status.open() || status == PurchaseOrderStatus.RECEIVED) {
            boolean complete = items.stream().allMatch(PurchaseOrderItem::complete);
            boolean anyReceived = items.stream().anyMatch(i -> i.getReceivedQty().signum() > 0);
            status = complete ? PurchaseOrderStatus.RECEIVED
                    : anyReceived ? PurchaseOrderStatus.PARTIALLY_RECEIVED : PurchaseOrderStatus.ORDERED;
            closedAt = complete ? now : null;
        }
        this.updatedAt = now;
        return lineByProduct;
    }

    public void requireDraft() {
        if (status != PurchaseOrderStatus.DRAFT) {
            throw new BusinessException(ErrorCode.DOCUMENT_NOT_DRAFT);
        }
    }

    /** Просрочка в днях (BR-152): ожидаемая дата в прошлом у открытого заказа, иначе 0. */
    public int overdueDays(LocalDate today) {
        if (!status.open() || expectedDate == null || !expectedDate.isBefore(today)) {
            return 0;
        }
        return Math.toIntExact(java.time.temporal.ChronoUnit.DAYS.between(expectedDate, today));
    }

    public Long getId() {
        return id;
    }

    public long getStoreId() {
        return storeId;
    }

    public long getNumber() {
        return number;
    }

    public long getSupplierId() {
        return supplierId;
    }

    public PurchaseOrderStatus getStatus() {
        return status;
    }

    public LocalDate getExpectedDate() {
        return expectedDate;
    }

    public String getComment() {
        return comment;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getOrderedAt() {
        return orderedAt;
    }

    public Instant getClosedAt() {
        return closedAt;
    }

    public long getVersion() {
        return version;
    }

    public List<PurchaseOrderItem> getItems() {
        return items;
    }
}
