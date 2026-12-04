package kg.groceryerp.sales.domain;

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
import org.springframework.data.domain.Persistable;

/**
 * Строка продажи: снимок товара и цены, скидки и кто их дал (BR-086, BR-111), себестоимость по средней
 * (BR-007). Количество и деньги не меняются; {@code returnedQty} изменит модуль возвратов (Sprint 7).
 */
@Entity
@Table(name = "sale_item")
public class SaleItem implements Persistable<Long> {

    /** Всё, что фиксируется в строке при проведении. */
    public record Data(long id, int lineNo, long productId, String productName, String unit, BigDecimal quantity,
                       BigDecimal basePrice, DiscountType discountType, BigDecimal discountValue, Long discountAppliedBy,
                       BigDecimal unitCost, SaleMath.LineResult money, LocalDate businessDate) {
    }

    @Id
    private Long id;

    private long storeId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sale_id", nullable = false, updatable = false)
    private Sale sale;

    private short lineNo;
    private long productId;
    private String productName;
    private String unit;
    private BigDecimal quantity;
    private BigDecimal basePrice;
    private BigDecimal grossAmount;

    @Enumerated(EnumType.STRING)
    private DiscountType lineDiscountType;

    private BigDecimal lineDiscountValue;
    private BigDecimal lineDiscountAmount;
    private BigDecimal receiptDiscountAmount;
    private BigDecimal markdownAmount;
    private BigDecimal totalAmount;
    private Long discountAppliedBy;
    private BigDecimal unitCost;
    private BigDecimal costAmount;
    private BigDecimal returnedQty;
    private BigDecimal returnedAmount;
    private LocalDate businessDate;

    @OneToMany(mappedBy = "item", cascade = CascadeType.PERSIST)
    @OrderBy("id")
    @BatchSize(size = 100)
    private List<SaleAllocation> allocations = new ArrayList<>();

    @Transient
    private boolean isNew;

    protected SaleItem() {
    }

    static SaleItem of(Sale sale, Data data) {
        SaleItem item = new SaleItem();
        item.id = data.id();
        item.storeId = sale.getStoreId();
        item.sale = sale;
        item.lineNo = (short) data.lineNo();
        item.productId = data.productId();
        item.productName = data.productName();
        item.unit = data.unit();
        item.quantity = data.quantity();
        item.basePrice = data.basePrice();
        item.grossAmount = data.money().gross();
        item.lineDiscountType = data.discountType();
        item.lineDiscountValue = data.discountValue();
        item.lineDiscountAmount = data.money().lineDiscount();
        item.receiptDiscountAmount = data.money().receiptDiscount();
        item.markdownAmount = data.money().markdown();
        item.totalAmount = data.money().total();
        item.discountAppliedBy = data.discountAppliedBy();
        item.unitCost = data.unitCost();
        item.costAmount = data.money().costAmount();
        item.returnedQty = BigDecimal.ZERO.setScale(3);
        item.returnedAmount = BigDecimal.ZERO.setScale(2);
        item.businessDate = data.businessDate();
        item.isNew = true;
        return item;
    }

    public SaleAllocation addAllocation(long batchId, BigDecimal quantity, BigDecimal unitPrice, boolean manual) {
        SaleAllocation allocation = SaleAllocation.of(this, batchId, quantity, unitPrice, manual);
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

    public BigDecimal getBasePrice() {
        return basePrice;
    }

    public BigDecimal getGrossAmount() {
        return grossAmount;
    }

    public DiscountType getLineDiscountType() {
        return lineDiscountType;
    }

    public BigDecimal getLineDiscountValue() {
        return lineDiscountValue;
    }

    public BigDecimal getLineDiscountAmount() {
        return lineDiscountAmount;
    }

    public BigDecimal getReceiptDiscountAmount() {
        return receiptDiscountAmount;
    }

    public BigDecimal getMarkdownAmount() {
        return markdownAmount;
    }

    public BigDecimal getTotalAmount() {
        return totalAmount;
    }

    public BigDecimal getUnitCost() {
        return unitCost;
    }

    public BigDecimal getCostAmount() {
        return costAmount;
    }

    public BigDecimal getReturnedQty() {
        return returnedQty;
    }

    public List<SaleAllocation> getAllocations() {
        return allocations;
    }
}
