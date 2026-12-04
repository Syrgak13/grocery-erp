package kg.groceryerp.inventory.domain;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import kg.groceryerp.catalog.api.ProductSnapshot;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import org.hibernate.annotations.BatchSize;
import org.springframework.data.domain.Persistable;

/**
 * Инвентаризация (FR-081–FR-087). Строки фиксируются при создании; в черновик вводятся фактические
 * количества, проведение считает разницу от остатка на момент проведения (D-058).
 */
@Entity
@Table(name = "stock_count")
public class StockCount implements Persistable<Long> {

    @Id
    private Long id;

    @Column(nullable = false, updatable = false)
    private long storeId;

    private Long number;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private StockCountScope scopeType;

    @Column(updatable = false)
    private Long scopeCategoryId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private StockCountStatus status;

    private LocalDate businessDate;
    private BigDecimal shortageCost;
    private BigDecimal surplusCost;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @Column(nullable = false, updatable = false)
    private long createdBy;

    @Column(nullable = false)
    private Instant updatedAt;

    private Instant postedAt;
    private Long postedBy;

    @Version
    private long version;

    @OneToMany(mappedBy = "stockCount", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("productName, productId")
    @BatchSize(size = 100)
    private List<StockCountItem> items = new ArrayList<>();

    @Transient
    private boolean isNew;

    protected StockCount() {
    }

    public static StockCount draft(long id, long storeId, StockCountScope scope, Long categoryId,
                                   List<ProductSnapshot> products, Instant now, long userId) {
        StockCount doc = new StockCount();
        doc.id = id;
        doc.storeId = storeId;
        doc.scopeType = scope;
        doc.scopeCategoryId = categoryId;
        doc.status = StockCountStatus.DRAFT;
        doc.createdAt = now;
        doc.createdBy = userId;
        doc.updatedAt = now;
        doc.isNew = true;
        for (ProductSnapshot product : products) {
            doc.items.add(StockCountItem.of(doc, product));
        }
        return doc;
    }

    public void requireDraft() {
        if (status != StockCountStatus.DRAFT) {
            throw new BusinessException(ErrorCode.DOCUMENT_NOT_DRAFT);
        }
    }

    public void touch(Instant now) {
        updatedAt = now;
    }

    public void post(long number, LocalDate businessDate, Instant now, long userId) {
        requireDraft();
        BigDecimal shortage = BigDecimal.ZERO.setScale(2);
        BigDecimal surplus = BigDecimal.ZERO.setScale(2);
        for (StockCountItem item : items) {
            if (item.getDiffQty() == null) {
                continue;
            }
            if (item.getDiffQty().signum() < 0) {
                shortage = shortage.add(item.getCostAmount());
            } else if (item.getDiffQty().signum() > 0) {
                surplus = surplus.add(item.getCostAmount());
            }
        }
        this.number = number;
        this.status = StockCountStatus.POSTED;
        this.businessDate = businessDate;
        this.shortageCost = shortage;
        this.surplusCost = surplus;
        this.postedAt = now;
        this.postedBy = userId;
        this.updatedAt = now;
    }

    public StockCountItem item(long productId) {
        return items.stream().filter(i -> i.getProductId() == productId).findFirst().orElse(null);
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

    public Long getNumber() {
        return number;
    }

    public StockCountScope getScopeType() {
        return scopeType;
    }

    public Long getScopeCategoryId() {
        return scopeCategoryId;
    }

    public StockCountStatus getStatus() {
        return status;
    }

    public LocalDate getBusinessDate() {
        return businessDate;
    }

    public BigDecimal getShortageCost() {
        return shortageCost;
    }

    public BigDecimal getSurplusCost() {
        return surplusCost;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public long getCreatedBy() {
        return createdBy;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Instant getPostedAt() {
        return postedAt;
    }

    public long getVersion() {
        return version;
    }

    public List<StockCountItem> getItems() {
        return items;
    }
}
