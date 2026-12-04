package kg.groceryerp.returns.domain;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.Immutable;
import org.springframework.data.domain.Persistable;

/**
 * Строка возврата: доли суммы, скидок и себестоимости строки продажи (BR-093, D-061 п. 1), себестоимость единицы —
 * из строки продажи (BR-002). {@code condition} — выбранное состояние, {@code forcedDamaged} — часть ушла в брак,
 * потому что партия истекла (BR-094).
 */
@Entity
@Immutable
@Table(name = "return_item")
public class ReturnItem implements Persistable<Long> {

    /** Всё, что фиксируется в строке при проведении. */
    public record Data(long id, long saleItemId, long productId, String productName, String unit, BigDecimal quantity,
                       ReturnCondition condition, boolean forcedDamaged, BigDecimal refundAmount,
                       BigDecimal lineDiscountAmount, BigDecimal receiptDiscountAmount, BigDecimal unitCost,
                       BigDecimal costAmount, LocalDate businessDate) {
    }

    @Id
    private Long id;

    private long storeId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "customer_return_id", nullable = false, updatable = false)
    private CustomerReturn customerReturn;

    private short lineNo;
    private long saleItemId;
    private long productId;
    private String productName;
    private String unit;
    private BigDecimal quantity;

    @Enumerated(EnumType.STRING)
    private ReturnCondition condition;

    private boolean forcedDamaged;
    private BigDecimal refundAmount;
    private BigDecimal lineDiscountAmount;
    private BigDecimal receiptDiscountAmount;
    private BigDecimal unitCost;
    private BigDecimal costAmount;
    private LocalDate businessDate;

    @OneToMany(mappedBy = "item", cascade = CascadeType.PERSIST)
    @OrderBy("id")
    @BatchSize(size = 100)
    private List<ReturnAllocation> allocations = new ArrayList<>();

    @Transient
    private boolean isNew;

    protected ReturnItem() {
    }

    static ReturnItem of(CustomerReturn doc, int lineNo, Data data) {
        ReturnItem item = new ReturnItem();
        item.id = data.id();
        item.storeId = doc.getStoreId();
        item.customerReturn = doc;
        item.lineNo = (short) lineNo;
        item.saleItemId = data.saleItemId();
        item.productId = data.productId();
        item.productName = data.productName();
        item.unit = data.unit();
        item.quantity = data.quantity();
        item.condition = data.condition();
        item.forcedDamaged = data.forcedDamaged();
        item.refundAmount = data.refundAmount();
        item.lineDiscountAmount = data.lineDiscountAmount();
        item.receiptDiscountAmount = data.receiptDiscountAmount();
        item.unitCost = data.unitCost();
        item.costAmount = data.costAmount();
        item.businessDate = data.businessDate();
        item.isNew = true;
        return item;
    }

    public ReturnAllocation addAllocation(long saleAllocationId, long batchId, BigDecimal quantity, boolean damaged) {
        ReturnAllocation allocation = ReturnAllocation.of(this, saleAllocationId, batchId, quantity, damaged);
        allocations.add(allocation);
        return allocation;
    }

    @Override
    public Long getId() {
        return id;
    }

    @Override
    public boolean isNew() {
        return isNew;
    }

    @PostLoad
    @PostPersist
    void markNotNew() {
        isNew = false;
    }

    public long getStoreId() {
        return storeId;
    }

    public int getLineNo() {
        return lineNo;
    }

    public long getSaleItemId() {
        return saleItemId;
    }

    public long getProductId() {
        return productId;
    }

    public String getProductName() {
        return productName;
    }

    public String getUnit() {
        return unit;
    }

    public BigDecimal getQuantity() {
        return quantity;
    }

    public ReturnCondition getCondition() {
        return condition;
    }

    public boolean isForcedDamaged() {
        return forcedDamaged;
    }

    public BigDecimal getRefundAmount() {
        return refundAmount;
    }

    public BigDecimal getLineDiscountAmount() {
        return lineDiscountAmount;
    }

    public BigDecimal getReceiptDiscountAmount() {
        return receiptDiscountAmount;
    }

    public BigDecimal getUnitCost() {
        return unitCost;
    }

    public BigDecimal getCostAmount() {
        return costAmount;
    }

    public List<ReturnAllocation> getAllocations() {
        return allocations;
    }
}
