package kg.groceryerp.inventory.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import org.hibernate.annotations.Immutable;

/** Движение запаса (FR-071): только добавление — права UPDATE/DELETE у приложения отозваны в БД. */
@Entity
@Immutable
@Table(name = "stock_movement")
public class StockMovement {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private long storeId;
    private long productId;
    private long batchId;

    @Enumerated(EnumType.STRING)
    private MovementType type;

    private BigDecimal qtyDelta;
    private BigDecimal unitCost;
    private BigDecimal costAmount;
    private BigDecimal avgCostAfter;
    private BigDecimal qtyAfterProduct;
    private String docType;
    private long docId;
    private Long docLineId;
    private LocalDate businessDate;

    @Column(updatable = false)
    private Instant createdAt;

    private long createdBy;

    protected StockMovement() {
    }

    public static StockMovement of(long storeId, Batch batch, MovementType type, BigDecimal qtyDelta, BigDecimal unitCost,
                                   BigDecimal avgCostAfter, BigDecimal qtyAfterProduct, String docType, long docId,
                                   Long docLineId, LocalDate businessDate, Instant now, long userId) {
        StockMovement movement = new StockMovement();
        movement.storeId = storeId;
        movement.productId = batch.getProductId();
        movement.batchId = batch.getId();
        movement.type = type;
        movement.qtyDelta = qtyDelta;
        movement.unitCost = unitCost;
        BigDecimal amount = WeightedAverageCost.amount(qtyDelta, unitCost);
        movement.costAmount = qtyDelta.signum() < 0 ? amount.negate() : amount;
        movement.avgCostAfter = avgCostAfter;
        movement.qtyAfterProduct = qtyAfterProduct;
        movement.docType = docType;
        movement.docId = docId;
        movement.docLineId = docLineId;
        movement.businessDate = businessDate;
        movement.createdAt = now;
        movement.createdBy = userId;
        return movement;
    }

    public Long getId() {
        return id;
    }

    public long getProductId() {
        return productId;
    }

    public long getBatchId() {
        return batchId;
    }

    public MovementType getType() {
        return type;
    }

    public BigDecimal getQtyDelta() {
        return qtyDelta;
    }

    public BigDecimal getUnitCost() {
        return unitCost;
    }

    public BigDecimal getCostAmount() {
        return costAmount;
    }

    public BigDecimal getAvgCostAfter() {
        return avgCostAfter;
    }

    public BigDecimal getQtyAfterProduct() {
        return qtyAfterProduct;
    }

    public String getDocType() {
        return docType;
    }

    public long getDocId() {
        return docId;
    }

    public LocalDate getBusinessDate() {
        return businessDate;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public long getCreatedBy() {
        return createdBy;
    }
}
