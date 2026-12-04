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
import org.hibernate.annotations.Immutable;

/** Строка списания: партия, количество, причина и снимок товара и себестоимости (BR-007, BR-111). */
@Entity
@Immutable
@Table(name = "write_off_item")
public class WriteOffItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false)
    private long storeId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "write_off_id", nullable = false, updatable = false)
    private WriteOff writeOff;

    private int lineNo;
    private long batchId;
    private long productId;
    private String productName;
    private String unit;
    private BigDecimal quantity;

    @Enumerated(EnumType.STRING)
    private WriteOffReason reason;

    private String comment;
    private BigDecimal unitCost;
    private BigDecimal costAmount;

    protected WriteOffItem() {
    }

    static WriteOffItem of(WriteOff doc, int lineNo, long batchId, long productId, String productName, String unit,
                           BigDecimal quantity, WriteOffReason reason, String comment, BigDecimal unitCost) {
        WriteOffItem item = new WriteOffItem();
        item.storeId = doc.getStoreId();
        item.writeOff = doc;
        item.lineNo = lineNo;
        item.batchId = batchId;
        item.productId = productId;
        item.productName = productName;
        item.unit = unit;
        item.quantity = quantity;
        item.reason = reason;
        item.comment = comment;
        item.unitCost = unitCost;
        item.costAmount = WeightedAverageCost.amount(quantity, unitCost);
        return item;
    }

    public Long getId() {
        return id;
    }

    public int getLineNo() {
        return lineNo;
    }

    public long getBatchId() {
        return batchId;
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

    public WriteOffReason getReason() {
        return reason;
    }

    public String getComment() {
        return comment;
    }

    public BigDecimal getUnitCost() {
        return unitCost;
    }

    public BigDecimal getCostAmount() {
        return costAmount;
    }
}
