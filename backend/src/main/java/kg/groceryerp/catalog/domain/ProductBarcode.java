package kg.groceryerp.catalog.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** Штрихкод товара; {@code productActive} — копия статуса товара для уникального индекса (FR-034). */
@Entity
@Table(name = "product_barcode")
public class ProductBarcode {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false)
    private long storeId;

    @Column(nullable = false, updatable = false)
    private long productId;

    @Column(nullable = false, updatable = false)
    private String barcode;

    private boolean productActive;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    protected ProductBarcode() {
    }

    public static ProductBarcode of(long storeId, long productId, String barcode, Instant now) {
        ProductBarcode entity = new ProductBarcode();
        entity.storeId = storeId;
        entity.productId = productId;
        entity.barcode = barcode;
        entity.productActive = true;
        entity.createdAt = now;
        return entity;
    }

    public void setProductActive(boolean productActive) {
        this.productActive = productActive;
    }

    public Long getId() {
        return id;
    }

    public long getProductId() {
        return productId;
    }

    public String getBarcode() {
        return barcode;
    }
}
