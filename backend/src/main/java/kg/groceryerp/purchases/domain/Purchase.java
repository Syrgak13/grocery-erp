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
import org.hibernate.annotations.BatchSize;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;

/**
 * Приёмка (накладная поставщика, FR-051–FR-054). Черновик меняется свободно; проведённая — неизменяема,
 * исправление только отменой (CLAUDE.md, правило 6).
 */
@Entity
@Table(name = "purchase")
public class Purchase {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false)
    private long storeId;

    private Long number;
    private Long supplierId;
    private Long purchaseOrderId;
    private String invoiceNumber;
    private LocalDate invoiceDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PurchaseStatus status;

    private BigDecimal totalAmount;
    private LocalDate businessDate;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false, updatable = false)
    private long createdBy;

    @Column(nullable = false)
    private Instant updatedAt;

    private Instant postedAt;
    private Long postedBy;
    private Instant cancelledAt;
    private Long cancelledBy;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PaymentStatus paymentStatus = PaymentStatus.UNPAID;

    private Instant paidAt;
    private Long paidBy;

    @Version
    private long version;

    @OneToMany(mappedBy = "purchase", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("lineNo")
    @BatchSize(size = 100)
    private List<PurchaseItem> items = new ArrayList<>();

    protected Purchase() {
    }

    public static Purchase draft(long storeId, long userId, Instant now) {
        Purchase purchase = new Purchase();
        purchase.storeId = storeId;
        purchase.status = PurchaseStatus.DRAFT;
        purchase.createdAt = now;
        purchase.createdBy = userId;
        purchase.updatedAt = now;
        return purchase;
    }

    /** Приёмка по заказу поставщику (FR-058); ставится один раз при создании черновика. */
    public void linkOrder(long orderId) {
        requireDraft();
        this.purchaseOrderId = orderId;
    }

    public Long getPurchaseOrderId() {
        return purchaseOrderId;
    }

    /** Заполнить черновик: шапка и строки целиком заменяются (FR-053). */
    public void edit(Long supplierId, String invoiceNumber, LocalDate invoiceDate, List<PurchaseLine> lines, Instant now) {
        requireDraft();
        this.supplierId = supplierId;
        this.invoiceNumber = invoiceNumber;
        this.invoiceDate = invoiceDate;
        items.clear();
        for (int i = 0; i < lines.size(); i++) {
            items.add(PurchaseItem.of(this, i + 1, lines.get(i)));
        }
        this.updatedAt = now;
    }

    public void post(long number, Map<Long, Long> batchByItem, LocalDate businessDate, long userId, Instant now) {
        requireDraft();
        for (PurchaseItem item : items) {
            item.attachBatch(batchByItem.get(item.getId()));
        }
        this.number = number;
        this.totalAmount = total();
        this.businessDate = businessDate;
        this.status = PurchaseStatus.POSTED;
        this.postedAt = now;
        this.postedBy = userId;
        this.updatedAt = now;
    }

    public void cancel(long userId, Instant now) {
        if (status != PurchaseStatus.POSTED) {
            throw new BusinessException(ErrorCode.DOCUMENT_NOT_POSTED);
        }
        this.status = PurchaseStatus.CANCELLED;
        this.cancelledAt = now;
        this.cancelledBy = userId;
        this.updatedAt = now;
    }

    /** FR-046: отметить оплату можно только у проведённой приёмки; повтор того же статуса ничего не меняет. */
    public boolean changePayment(PaymentStatus next, long userId, Instant now) {
        if (status != PurchaseStatus.POSTED) {
            throw new BusinessException(ErrorCode.DOCUMENT_NOT_POSTED);
        }
        if (paymentStatus == next) {
            return false;
        }
        this.paymentStatus = next;
        this.paidAt = next == PaymentStatus.PAID ? now : null;
        this.paidBy = next == PaymentStatus.PAID ? userId : null;
        this.updatedAt = now;
        return true;
    }

    public PaymentStatus getPaymentStatus() {
        return paymentStatus;
    }

    public Instant getPaidAt() {
        return paidAt;
    }

    public void requireDraft() {
        if (status != PurchaseStatus.DRAFT) {
            throw new BusinessException(ErrorCode.DOCUMENT_NOT_DRAFT);
        }
    }

    /** Сумма документа: Σ сумм строк (FR-056); у проведённого — зафиксированная. */
    public BigDecimal total() {
        if (totalAmount != null) {
            return totalAmount;
        }
        return items.stream().map(PurchaseItem::getLineAmount).reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
    }

    public Long getId() {
        return id;
    }

    public long getStoreId() {
        return storeId;
    }

    public Long getNumber() {
        return number;
    }

    public Long getSupplierId() {
        return supplierId;
    }

    public String getInvoiceNumber() {
        return invoiceNumber;
    }

    public LocalDate getInvoiceDate() {
        return invoiceDate;
    }

    public PurchaseStatus getStatus() {
        return status;
    }

    public LocalDate getBusinessDate() {
        return businessDate;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public long getCreatedBy() {
        return createdBy;
    }

    public Instant getPostedAt() {
        return postedAt;
    }

    public Instant getCancelledAt() {
        return cancelledAt;
    }

    public long getVersion() {
        return version;
    }

    public List<PurchaseItem> getItems() {
        return items;
    }
}
