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

/**
 * Партия (FR-061). Количество меняется только движениями (FR-066): методы ниже вызывает лишь
 * сервис движений, маршрута API для прямого изменения нет (AC-BATCH-05).
 */
@Entity
@Table(name = "batch")
public class Batch {

    public static final String SOURCE_PURCHASE = "PURCHASE";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false)
    private long storeId;

    @Column(nullable = false, updatable = false)
    private long number;

    @Column(nullable = false, updatable = false)
    private long productId;

    @Column(nullable = false, updatable = false)
    private String sourceType;

    @Column(nullable = false, updatable = false)
    private long sourceId;

    @Column(nullable = false, updatable = false)
    private Instant receivedAt;

    private LocalDate expiryDate;
    private LocalDate productionDate;

    @Column(nullable = false, updatable = false)
    private BigDecimal initialQty;

    @Column(nullable = false)
    private BigDecimal qtyOnHand;

    @Column(nullable = false, updatable = false)
    private BigDecimal unitCost;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private BatchStatus status;

    protected Batch() {
    }

    public static Batch received(long storeId, long number, long productId, String sourceType, long sourceId, Instant now,
                                 LocalDate expiryDate, LocalDate productionDate, BigDecimal quantity, BigDecimal unitCost) {
        Batch batch = new Batch();
        batch.storeId = storeId;
        batch.number = number;
        batch.productId = productId;
        batch.sourceType = sourceType;
        batch.sourceId = sourceId;
        batch.receivedAt = now;
        batch.expiryDate = expiryDate;
        batch.productionDate = productionDate;
        batch.initialQty = quantity;
        batch.qtyOnHand = quantity;
        batch.unitCost = unitCost;
        batch.status = BatchStatus.ACTIVE;
        return batch;
    }

    /** Расход из партии; при нуле — DEPLETED (AC-BATCH-02). */
    public void issue(BigDecimal quantity) {
        BigDecimal next = qtyOnHand.subtract(quantity);
        if (next.signum() < 0) {
            throw new IllegalStateException("batch would become negative");
        }
        qtyOnHand = next;
        if (next.signum() == 0 && status == BatchStatus.ACTIVE) {
            status = BatchStatus.DEPLETED;
        }
    }

    /** Партия не тронута: весь приход на месте (условие сторно приёмки, BR-192). */
    public boolean isUntouched() {
        return qtyOnHand.compareTo(initialQty) == 0;
    }

    public boolean isExpiredOn(LocalDate today) {
        return expiryDate != null && expiryDate.isBefore(today);
    }

    public Long getId() {
        return id;
    }

    public long getNumber() {
        return number;
    }

    public long getProductId() {
        return productId;
    }

    public String getSourceType() {
        return sourceType;
    }

    public long getSourceId() {
        return sourceId;
    }

    public Instant getReceivedAt() {
        return receivedAt;
    }

    public LocalDate getExpiryDate() {
        return expiryDate;
    }

    public LocalDate getProductionDate() {
        return productionDate;
    }

    public BigDecimal getInitialQty() {
        return initialQty;
    }

    public BigDecimal getQtyOnHand() {
        return qtyOnHand;
    }

    public BigDecimal getUnitCost() {
        return unitCost;
    }

    public BatchStatus getStatus() {
        return status;
    }
}
