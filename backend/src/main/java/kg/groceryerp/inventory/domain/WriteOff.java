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
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.hibernate.annotations.BatchSize;
import org.springframework.data.domain.Persistable;

/**
 * Документ списания (FR-121–FR-125). Проводится сразу и дальше не меняется (CLAUDE.md, правило 6):
 * единственный переход — POSTED → REVERSED при сторно. Идентификатор выдаётся заранее (D-058).
 */
@Entity
@Table(name = "write_off")
public class WriteOff implements Persistable<Long> {

    @Id
    private Long id;

    @Column(nullable = false, updatable = false)
    private long storeId;

    @Column(nullable = false, updatable = false)
    private long number;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private WriteOffKind kind;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private WriteOffStatus status;

    @Column(updatable = false)
    private Long reversedWriteOffId;

    @Column(nullable = false, updatable = false)
    private BigDecimal totalCost;

    /** Возврат покупателя, брак из которого списан этим документом (kind = RETURN_DAMAGED, BR-094). */
    @Column(updatable = false)
    private Long customerReturnId;

    @Column(nullable = false, updatable = false)
    private LocalDate businessDate;

    @Column(nullable = false, updatable = false)
    private Instant postedAt;

    @Column(nullable = false, updatable = false)
    private long postedBy;

    private Instant reversedAt;
    private Long reversedBy;

    @OneToMany(mappedBy = "writeOff", cascade = CascadeType.PERSIST)
    @OrderBy("lineNo")
    @BatchSize(size = 100)
    private List<WriteOffItem> items = new ArrayList<>();

    @Transient
    private boolean isNew;

    protected WriteOff() {
    }

    public static WriteOff posted(long id, long storeId, long number, WriteOffKind kind, Long reversedWriteOffId,
                                  LocalDate businessDate, Instant now, long userId) {
        WriteOff doc = new WriteOff();
        doc.id = id;
        doc.storeId = storeId;
        doc.number = number;
        doc.kind = kind;
        doc.status = WriteOffStatus.POSTED;
        doc.reversedWriteOffId = reversedWriteOffId;
        doc.totalCost = BigDecimal.ZERO.setScale(2);
        doc.businessDate = businessDate;
        doc.postedAt = now;
        doc.postedBy = userId;
        doc.isNew = true;
        return doc;
    }

    /** Списание брака из возврата покупателя (BR-094): проводится вместе с возвратом. */
    public static WriteOff returnDamaged(long id, long storeId, long number, long customerReturnId,
                                         LocalDate businessDate, Instant now, long userId) {
        WriteOff doc = posted(id, storeId, number, WriteOffKind.RETURN_DAMAGED, null, businessDate, now, userId);
        doc.customerReturnId = customerReturnId;
        return doc;
    }

    /** Строка с зафиксированной себестоимостью (BR-007, BR-102); итог — сумма округлённых строк (BR-073). */
    public WriteOffItem addLine(long batchId, long productId, String productName, String unit, BigDecimal quantity,
                                WriteOffReason reason, String comment, BigDecimal unitCost) {
        WriteOffItem item = WriteOffItem.of(this, items.size() + 1, batchId, productId, productName, unit, quantity, reason,
                comment, unitCost);
        items.add(item);
        totalCost = totalCost.add(item.getCostAmount());
        return item;
    }

    /** BR-104: отменить можно один раз и только проведённое обычное списание. */
    public void markReversed(long userId, Instant now) {
        status = WriteOffStatus.REVERSED;
        reversedAt = now;
        reversedBy = userId;
    }

    public boolean canBeReversed() {
        // Брак из возврата — часть проведённого возврата: его не отменяют отдельно (BR-104, CLAUDE.md правило 6)
        return status == WriteOffStatus.POSTED && kind != WriteOffKind.REVERSAL && kind != WriteOffKind.RETURN_DAMAGED;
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

    public WriteOffKind getKind() {
        return kind;
    }

    public WriteOffStatus getStatus() {
        return status;
    }

    public Long getReversedWriteOffId() {
        return reversedWriteOffId;
    }

    public Long getCustomerReturnId() {
        return customerReturnId;
    }

    public BigDecimal getTotalCost() {
        return totalCost;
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

    public Instant getReversedAt() {
        return reversedAt;
    }

    public List<WriteOffItem> getItems() {
        return items;
    }
}
