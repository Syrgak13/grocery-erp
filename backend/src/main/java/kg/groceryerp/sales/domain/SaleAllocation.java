package kg.groceryerp.sales.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.math.RoundingMode;

/** Часть строки из одной партии (BR-031): возврат вернёт товар в эту же партию (BR-035). */
@Entity
@Table(name = "sale_batch_allocation")
public class SaleAllocation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private long storeId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sale_item_id", nullable = false, updatable = false)
    private SaleItem item;

    private long batchId;
    private BigDecimal quantity;
    private BigDecimal unitPrice;
    private BigDecimal amount;
    private boolean manual;
    private BigDecimal returnedQty;

    protected SaleAllocation() {
    }

    static SaleAllocation of(SaleItem item, long batchId, BigDecimal quantity, BigDecimal unitPrice, boolean manual) {
        SaleAllocation allocation = new SaleAllocation();
        allocation.storeId = item.getStoreId();
        allocation.item = item;
        allocation.batchId = batchId;
        allocation.quantity = quantity;
        allocation.unitPrice = unitPrice;
        allocation.amount = quantity.multiply(unitPrice).setScale(2, RoundingMode.HALF_UP);
        allocation.manual = manual;
        allocation.returnedQty = BigDecimal.ZERO.setScale(3);
        return allocation;
    }

    public long getBatchId() {
        return batchId;
    }

    public BigDecimal getQuantity() {
        return quantity;
    }

    public BigDecimal getUnitPrice() {
        return unitPrice;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public boolean isManual() {
        return manual;
    }
}
