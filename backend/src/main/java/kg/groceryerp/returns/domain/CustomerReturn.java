package kg.groceryerp.returns.domain;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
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
 * Возврат покупателя (FR-111). Существует только проведённым и не меняется (CLAUDE.md, правило 6); исходная
 * продажа тоже не меняется (BR-096). Идентификатор выдаётся заранее, как у продажи (D-058 п. 1).
 */
@Entity
@Immutable
@Table(name = "customer_return")
public class CustomerReturn implements Persistable<Long> {

    @Id
    private Long id;

    private long storeId;
    private long number;
    private long saleId;
    private BigDecimal refundAmount;
    private BigDecimal costAmount;
    private String refundMethod;
    private String reasonComment;
    private LocalDate businessDate;
    private Instant postedAt;
    private long postedBy;

    @OneToMany(mappedBy = "customerReturn", cascade = CascadeType.PERSIST)
    @OrderBy("lineNo")
    @BatchSize(size = 100)
    private List<ReturnItem> items = new ArrayList<>();

    @Transient
    private boolean isNew;

    protected CustomerReturn() {
    }

    /** {@code refundMethod} — способ оплаты исходного чека (D-061 п. 2). */
    public static CustomerReturn posted(long id, long storeId, long number, long saleId, String refundMethod,
                                        String reasonComment, LocalDate businessDate, Instant now, long userId) {
        CustomerReturn doc = new CustomerReturn();
        doc.id = id;
        doc.storeId = storeId;
        doc.number = number;
        doc.saleId = saleId;
        doc.refundMethod = refundMethod;
        doc.reasonComment = reasonComment;
        doc.refundAmount = BigDecimal.ZERO.setScale(2);
        doc.costAmount = BigDecimal.ZERO.setScale(2);
        doc.businessDate = businessDate;
        doc.postedAt = now;
        doc.postedBy = userId;
        doc.isNew = true;
        return doc;
    }

    /** Итоги — суммы округлённых строк (BR-073). */
    public ReturnItem addItem(ReturnItem.Data data) {
        ReturnItem item = ReturnItem.of(this, items.size() + 1, data);
        items.add(item);
        refundAmount = refundAmount.add(item.getRefundAmount());
        costAmount = costAmount.add(item.getCostAmount());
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

    public long getSaleId() {
        return saleId;
    }

    public BigDecimal getRefundAmount() {
        return refundAmount;
    }

    public BigDecimal getCostAmount() {
        return costAmount;
    }

    public String getRefundMethod() {
        return refundMethod;
    }

    public String getReasonComment() {
        return reasonComment;
    }

    public LocalDate getBusinessDate() {
        return businessDate;
    }

    public Instant getPostedAt() {
        return postedAt;
    }

    public long getPostedBy() {
        return postedBy;
    }

    public List<ReturnItem> getItems() {
        return items;
    }
}
