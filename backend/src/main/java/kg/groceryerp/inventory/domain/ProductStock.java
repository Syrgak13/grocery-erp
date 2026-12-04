package kg.groceryerp.inventory.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * Остаток и средняя себестоимость товара (ALGORITHMS §2.1). Строка — объект блокировки: все изменения
 * одного товара идут последовательно (ALGORITHMS §7.1).
 */
@Entity
@Table(name = "product_stock")
@IdClass(ProductStockId.class)
public class ProductStock {

    @Id
    private long storeId;

    @Id
    private long productId;

    @Column(nullable = false)
    private BigDecimal qtyOnHand;

    private BigDecimal avgCost;
    private BigDecimal lastPurchasePrice;
    private LocalDate firstReceiptDate;

    @Column(nullable = false)
    private Instant updatedAt;

    protected ProductStock() {
    }

    /** Приход: остаток растёт, средняя пересчитывается (BR-001). Возвращает новую среднюю. */
    public BigDecimal receive(BigDecimal quantity, BigDecimal unitCost, LocalDate businessDate, Instant now) {
        avgCost = WeightedAverageCost.afterReceipt(qtyOnHand, avgCost, quantity, unitCost);
        qtyOnHand = qtyOnHand.add(quantity);
        lastPurchasePrice = unitCost;
        if (firstReceiptDate == null) {
            firstReceiptDate = businessDate;
        }
        updatedAt = now;
        return avgCost;
    }

    /**
     * Приход не от поставщика (сторно списания, излишек, начальный остаток): средняя по BR-001 с себестоимостью
     * {@code unitCost}, последняя закупочная цена не меняется. Возвращает новую среднюю.
     */
    public BigDecimal addBack(BigDecimal quantity, BigDecimal unitCost, Instant now) {
        avgCost = WeightedAverageCost.afterReceipt(qtyOnHand, avgCost, quantity, unitCost);
        qtyOnHand = qtyOnHand.add(quantity);
        updatedAt = now;
        return avgCost;
    }

    /** Расход по текущей средней: средняя не меняется (BR-003). */
    public void issue(BigDecimal quantity, Instant now) {
        BigDecimal next = qtyOnHand.subtract(quantity);
        if (next.signum() < 0) {
            throw new IllegalStateException("stock would become negative");
        }
        qtyOnHand = next;
        updatedAt = now;
    }

    public long getProductId() {
        return productId;
    }

    public BigDecimal getQtyOnHand() {
        return qtyOnHand;
    }

    public BigDecimal getAvgCost() {
        return avgCost;
    }

    public BigDecimal getLastPurchasePrice() {
        return lastPurchasePrice;
    }
}
