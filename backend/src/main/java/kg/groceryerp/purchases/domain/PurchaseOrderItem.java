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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Строка заказа: заказано, принято, отменено; ожидается = заказано − принято − отменено, не меньше 0 (BR-150). */
@Entity
@Table(name = "purchase_order_item")
public class PurchaseOrderItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false)
    private long storeId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "purchase_order_id", nullable = false, updatable = false)
    private PurchaseOrder order;

    private short lineNo;
    private long productId;
    private BigDecimal orderedQty;
    private BigDecimal receivedQty;
    private BigDecimal cancelledQty;
    private BigDecimal recommendedQty;

    @JdbcTypeCode(SqlTypes.JSON)
    private String explanation;

    protected PurchaseOrderItem() {
    }

    static PurchaseOrderItem of(PurchaseOrder order, int lineNo, PurchaseOrderLine line) {
        PurchaseOrderItem item = new PurchaseOrderItem();
        item.storeId = order.getStoreId();
        item.order = order;
        item.lineNo = (short) lineNo;
        item.productId = line.productId();
        item.orderedQty = line.quantity();
        item.receivedQty = BigDecimal.ZERO.setScale(3);
        item.cancelledQty = BigDecimal.ZERO.setScale(3);
        item.recommendedQty = line.recommendedQty();
        item.explanation = line.explanation();
        return item;
    }

    void receive(BigDecimal quantity) {
        receivedQty = receivedQty.add(quantity).max(BigDecimal.ZERO);
    }

    void cancelRemaining() {
        cancelledQty = cancelledQty.add(remaining());
    }

    /** Ожидается к поставке (BR-150). */
    public BigDecimal remaining() {
        return orderedQty.subtract(receivedQty).subtract(cancelledQty).max(BigDecimal.ZERO);
    }

    boolean complete() {
        return remaining().signum() == 0;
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

    public BigDecimal getOrderedQty() {
        return orderedQty;
    }

    public BigDecimal getReceivedQty() {
        return receivedQty;
    }

    public BigDecimal getCancelledQty() {
        return cancelledQty;
    }

    public BigDecimal getRecommendedQty() {
        return recommendedQty;
    }

    public String getExplanation() {
        return explanation;
    }
}
