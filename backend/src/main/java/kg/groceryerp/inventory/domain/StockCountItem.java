package kg.groceryerp.inventory.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import kg.groceryerp.catalog.api.ProductSnapshot;

/**
 * Строка инвентаризации — один товар (D-058). {@code expectedQtyAtEntry} — учёт в момент ввода факта;
 * при проведении фиксируются учёт на момент проведения, разница, себестоимость и признак
 * «изменилось во время пересчёта» (AC-ADJ-04).
 */
@Entity
@Table(name = "stock_count_item")
public class StockCountItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false)
    private long storeId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "stock_count_id", nullable = false, updatable = false)
    private StockCount stockCount;

    @Column(nullable = false, updatable = false)
    private long productId;

    @Column(nullable = false, updatable = false)
    private String productName;

    @Column(nullable = false, updatable = false)
    private String unit;

    @Column(nullable = false, updatable = false)
    private boolean trackExpiry;

    private BigDecimal expectedQtyAtEntry;
    private BigDecimal countedQty;
    private Instant countedAt;

    @Enumerated(EnumType.STRING)
    private AdjustmentReason reason;

    private String comment;
    private LocalDate newBatchExpiryDate;
    private BigDecimal ownerUnitCost;
    private BigDecimal qtyAtPosting;
    private BigDecimal diffQty;
    private BigDecimal unitCost;
    private BigDecimal costAmount;
    private boolean changedDuringCount;

    protected StockCountItem() {
    }

    static StockCountItem of(StockCount doc, ProductSnapshot product) {
        StockCountItem item = new StockCountItem();
        item.storeId = doc.getStoreId();
        item.stockCount = doc;
        item.productId = product.id();
        item.productName = product.name();
        item.unit = product.unit();
        item.trackExpiry = product.trackExpiry();
        return item;
    }

    /** Ввод факта: запоминается учёт в момент ввода, чтобы при проведении заметить изменение (AC-ADJ-04). */
    public void enter(BigDecimal counted, BigDecimal expectedNow, AdjustmentReason reason, String comment,
                      LocalDate expiryDate, BigDecimal ownerUnitCost, Instant now) {
        this.countedQty = counted;
        this.expectedQtyAtEntry = expectedNow;
        this.countedAt = now;
        this.reason = reason;
        this.comment = comment;
        this.newBatchExpiryDate = expiryDate;
        this.ownerUnitCost = ownerUnitCost;
    }

    /** Сбросить ввод: строка не участвует в проведении. */
    public void clear() {
        countedQty = null;
        expectedQtyAtEntry = null;
        countedAt = null;
        reason = null;
        comment = null;
        newBatchExpiryDate = null;
        ownerUnitCost = null;
    }

    public void post(BigDecimal qtyAtPosting, BigDecimal unitCost, boolean changed) {
        this.qtyAtPosting = qtyAtPosting;
        this.diffQty = countedQty.subtract(qtyAtPosting);
        this.unitCost = unitCost;
        this.costAmount = WeightedAverageCost.amount(diffQty.abs(), unitCost);
        this.changedDuringCount = changed;
    }

    public boolean isCounted() {
        return countedQty != null;
    }

    public Long getId() {
        return id;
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

    public boolean isTrackExpiry() {
        return trackExpiry;
    }

    public BigDecimal getExpectedQtyAtEntry() {
        return expectedQtyAtEntry;
    }

    public BigDecimal getCountedQty() {
        return countedQty;
    }

    public Instant getCountedAt() {
        return countedAt;
    }

    public AdjustmentReason getReason() {
        return reason;
    }

    public String getComment() {
        return comment;
    }

    public LocalDate getNewBatchExpiryDate() {
        return newBatchExpiryDate;
    }

    public BigDecimal getOwnerUnitCost() {
        return ownerUnitCost;
    }

    public BigDecimal getQtyAtPosting() {
        return qtyAtPosting;
    }

    public BigDecimal getDiffQty() {
        return diffQty;
    }

    public BigDecimal getUnitCost() {
        return unitCost;
    }

    public BigDecimal getCostAmount() {
        return costAmount;
    }

    public boolean isChangedDuringCount() {
        return changedDuringCount;
    }
}
