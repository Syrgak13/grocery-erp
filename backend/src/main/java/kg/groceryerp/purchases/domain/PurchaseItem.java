package kg.groceryerp.purchases.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;

/** Строка приёмки: снимок названия и единицы товара (BR-111), партия — после проведения. */
@Entity
@Table(name = "purchase_item")
public class PurchaseItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false)
    private long storeId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "purchase_id", nullable = false, updatable = false)
    private Purchase purchase;

    private short lineNo;
    private long productId;
    private BigDecimal quantity;
    private BigDecimal unitCost;
    private BigDecimal lineAmount;
    private LocalDate expiryDate;
    private LocalDate productionDate;
    private Long batchId;
    private Long purchaseOrderItemId;
    private String productName;
    private String unit;

    protected PurchaseItem() {
    }

    static PurchaseItem of(Purchase purchase, int lineNo, PurchaseLine line) {
        PurchaseItem item = new PurchaseItem();
        item.storeId = purchase.getStoreId();
        item.purchase = purchase;
        item.lineNo = (short) lineNo;
        item.productId = line.productId();
        item.quantity = line.quantity();
        item.unitCost = line.unitCost();
        item.lineAmount = line.lineAmount();
        item.expiryDate = line.expiryDate();
        item.productionDate = line.productionDate();
        item.productName = line.productName();
        item.unit = line.unit();
        return item;
    }

    void attachBatch(long batchId) {
        this.batchId = batchId;
    }

    /** Строка заказа, по которой принят товар (FR-058). */
    public void linkOrderItem(Long orderItemId) {
        this.purchaseOrderItemId = orderItemId;
    }

    public Long getPurchaseOrderItemId() {
        return purchaseOrderItemId;
    }

    public Long getId() {
        return id;
    }

    public int getLineNo() {
        return lineNo;
    }

    public long getProductId() {
        return productId;
    }

    public BigDecimal getQuantity() {
        return quantity;
    }

    public BigDecimal getUnitCost() {
        return unitCost;
    }

    public BigDecimal getLineAmount() {
        return lineAmount;
    }

    public LocalDate getExpiryDate() {
        return expiryDate;
    }

    public LocalDate getProductionDate() {
        return productionDate;
    }

    public Long getBatchId() {
        return batchId;
    }

    public String getProductName() {
        return productName;
    }

    public String getUnit() {
        return unit;
    }
}
