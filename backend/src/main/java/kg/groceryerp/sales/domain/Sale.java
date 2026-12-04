package kg.groceryerp.sales.domain;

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
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.Immutable;
import org.springframework.data.domain.Persistable;

/**
 * Продажа (FR-095). Существует только проведённой и не меняется (CLAUDE.md, правило 6): исправление —
 * возвратом (BR-110). Идентификатор выдаётся заранее, как у списания (D-058 п. 1).
 */
@Entity
@Immutable
@Table(name = "sale")
public class Sale implements Persistable<Long> {

    @Id
    private Long id;

    private long storeId;
    private long number;
    private long cashierId;

    @Enumerated(EnumType.STRING)
    private PaymentMethod paymentMethod;

    private BigDecimal grossAmount;
    private BigDecimal discountAmount;
    private BigDecimal totalAmount;
    private BigDecimal receiptDiscountPct;
    private BigDecimal cashReceived;
    private BigDecimal changeAmount;
    private BigDecimal costAmount;
    private LocalDate businessDate;
    private Instant postedAt;

    @OneToMany(mappedBy = "sale", cascade = CascadeType.PERSIST)
    @OrderBy("lineNo")
    @BatchSize(size = 100)
    private List<SaleItem> items = new ArrayList<>();

    @Transient
    private boolean isNew;

    protected Sale() {
    }

    public static Sale posted(long id, long storeId, long number, long cashierId, PaymentMethod paymentMethod,
                              SaleMath.Result money, BigDecimal receiptDiscountPct, BigDecimal cashReceived,
                              BigDecimal changeAmount, LocalDate businessDate, Instant now) {
        Sale sale = new Sale();
        sale.id = id;
        sale.storeId = storeId;
        sale.number = number;
        sale.cashierId = cashierId;
        sale.paymentMethod = paymentMethod;
        sale.grossAmount = money.gross();
        sale.discountAmount = money.discount();
        sale.totalAmount = money.total();
        sale.receiptDiscountPct = receiptDiscountPct;
        sale.cashReceived = cashReceived;
        sale.changeAmount = changeAmount;
        sale.costAmount = money.costAmount();
        sale.businessDate = businessDate;
        sale.postedAt = now;
        sale.isNew = true;
        return sale;
    }

    public SaleItem addItem(SaleItem.Data data) {
        SaleItem item = SaleItem.of(this, data);
        items.add(item);
        return item;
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

    public long getNumber() {
        return number;
    }

    public long getCashierId() {
        return cashierId;
    }

    public PaymentMethod getPaymentMethod() {
        return paymentMethod;
    }

    public BigDecimal getGrossAmount() {
        return grossAmount;
    }

    public BigDecimal getDiscountAmount() {
        return discountAmount;
    }

    public BigDecimal getTotalAmount() {
        return totalAmount;
    }

    public BigDecimal getReceiptDiscountPct() {
        return receiptDiscountPct;
    }

    public BigDecimal getCashReceived() {
        return cashReceived;
    }

    public BigDecimal getChangeAmount() {
        return changeAmount;
    }

    public BigDecimal getCostAmount() {
        return costAmount;
    }

    public LocalDate getBusinessDate() {
        return businessDate;
    }

    public Instant getPostedAt() {
        return postedAt;
    }

    public List<SaleItem> getItems() {
        return items;
    }
}
