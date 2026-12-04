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
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;

/**
 * Партия (FR-061). Количество меняется только движениями (FR-066): методы ниже вызывает лишь
 * сервис движений, маршрута API для прямого изменения нет (AC-BATCH-05).
 */
@Entity
@Table(name = "batch")
public class Batch {

    public static final String SOURCE_PURCHASE = "PURCHASE";
    public static final String SOURCE_STOCK_COUNT = "STOCK_COUNT";
    public static final String SOURCE_OPENING_BALANCE = "OPENING_BALANCE";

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

    private Instant blockedAt;
    private Long blockedBy;
    private String blockReason;

    /** Уценка партии (FR-064, BR-084): цена единицы ниже розничной; действует, пока OWNER её не снимет. */
    private BigDecimal markdownPrice;
    private Long markdownSetBy;
    private Instant markdownSetAt;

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

    /** Расход из партии; при нуле — DEPLETED (AC-BATCH-02). Заблокированную партию можно списать. */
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

    /** Возврат количества в партию (сторно списания, излишек инвентаризации); закончившаяся снова активна. */
    public void restore(BigDecimal quantity) {
        if (quantity.signum() <= 0) {
            throw new IllegalArgumentException("restored quantity must be positive");
        }
        qtyOnHand = qtyOnHand.add(quantity);
        if (status == BatchStatus.DEPLETED) {
            status = BatchStatus.ACTIVE;
        }
    }

    /** FR-063: заблокированная партия не входит в «доступно» и не продаётся, но её можно списать. */
    public void block(long userId, String reason, Instant now) {
        if (status == BatchStatus.BLOCKED) {
            return;
        }
        if (qtyOnHand.signum() == 0) {
            throw new BusinessException(ErrorCode.BATCH_DEPLETED);
        }
        status = BatchStatus.BLOCKED;
        blockedAt = now;
        blockedBy = userId;
        blockReason = reason;
    }

    public void unblock() {
        if (status != BatchStatus.BLOCKED) {
            return;
        }
        status = qtyOnHand.signum() == 0 ? BatchStatus.DEPLETED : BatchStatus.ACTIVE;
        blockedAt = null;
        blockedBy = null;
        blockReason = null;
    }

    /** Задать уценку: цена строго ниже розничной ({@code MARKDOWN_NOT_LOWER}), у партии есть остаток. */
    public void markDown(BigDecimal price, BigDecimal retailPrice, long userId, Instant now) {
        if (qtyOnHand.signum() == 0) {
            throw new BusinessException(ErrorCode.BATCH_DEPLETED);
        }
        if (price.compareTo(retailPrice) >= 0) {
            throw BusinessException.forField(ErrorCode.MARKDOWN_NOT_LOWER, "price",
                    java.util.Map.of("retailPrice", retailPrice.toPlainString()));
        }
        markdownPrice = price;
        markdownSetBy = userId;
        markdownSetAt = now;
    }

    public void clearMarkdown() {
        markdownPrice = null;
        markdownSetBy = null;
        markdownSetAt = null;
    }

    /** Цена продажи из этой партии: меньшая из розничной и уценки (BR-084). */
    public BigDecimal sellingPrice(BigDecimal retailPrice) {
        return markdownPrice == null ? retailPrice : markdownPrice.min(retailPrice);
    }

    public BigDecimal getMarkdownPrice() {
        return markdownPrice;
    }

    public boolean isBlocked() {
        return status == BatchStatus.BLOCKED;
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

    public Instant getBlockedAt() {
        return blockedAt;
    }

    public String getBlockReason() {
        return blockReason;
    }
}
