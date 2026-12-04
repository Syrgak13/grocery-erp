package kg.groceryerp.returns.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import org.hibernate.annotations.Immutable;

/** В какую партию вернулась часть строки (BR-035) и списана ли она сразу как брак (BR-094). */
@Entity
@Immutable
@Table(name = "return_allocation")
public class ReturnAllocation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private long storeId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "return_item_id", nullable = false, updatable = false)
    private ReturnItem item;

    private long saleBatchAllocationId;
    private long batchId;
    private BigDecimal quantity;
    private boolean damaged;

    protected ReturnAllocation() {
    }

    static ReturnAllocation of(ReturnItem item, long saleAllocationId, long batchId, BigDecimal quantity,
                               boolean damaged) {
        ReturnAllocation allocation = new ReturnAllocation();
        allocation.storeId = item.getStoreId();
        allocation.item = item;
        allocation.saleBatchAllocationId = saleAllocationId;
        allocation.batchId = batchId;
        allocation.quantity = quantity;
        allocation.damaged = damaged;
        return allocation;
    }

    public long getBatchId() {
        return batchId;
    }

    public BigDecimal getQuantity() {
        return quantity;
    }

    public boolean isDamaged() {
        return damaged;
    }
}
