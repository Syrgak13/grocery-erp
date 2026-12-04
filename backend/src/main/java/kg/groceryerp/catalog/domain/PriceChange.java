package kg.groceryerp.catalog.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;

/** Строка истории цен (FR-029). Только добавление: у роли приложения нет UPDATE и DELETE. */
@Entity
@Table(name = "product_price_history")
public class PriceChange {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false)
    private long storeId;

    @Column(nullable = false, updatable = false)
    private long productId;

    @Column(updatable = false, precision = 14, scale = 2)
    private BigDecimal oldPrice;

    @Column(nullable = false, updatable = false, precision = 14, scale = 2)
    private BigDecimal newPrice;

    @Column(nullable = false, updatable = false)
    private long changedBy;

    @Column(nullable = false, updatable = false)
    private Instant changedAt;

    protected PriceChange() {
    }

    public static PriceChange of(long storeId, long productId, BigDecimal oldPrice, BigDecimal newPrice,
                                 long changedBy, Instant now) {
        PriceChange change = new PriceChange();
        change.storeId = storeId;
        change.productId = productId;
        change.oldPrice = oldPrice;
        change.newPrice = newPrice;
        change.changedBy = changedBy;
        change.changedAt = now;
        return change;
    }

    public BigDecimal getOldPrice() {
        return oldPrice;
    }

    public BigDecimal getNewPrice() {
        return newPrice;
    }

    public long getChangedBy() {
        return changedBy;
    }

    public Instant getChangedAt() {
        return changedAt;
    }
}
