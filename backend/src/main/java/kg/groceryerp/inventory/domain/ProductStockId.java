package kg.groceryerp.inventory.domain;

import java.io.Serializable;
import java.util.Objects;

/** Составной ключ {@code product_stock}: (store_id, product_id). */
public class ProductStockId implements Serializable {

    private long storeId;
    private long productId;

    protected ProductStockId() {
    }

    public ProductStockId(long storeId, long productId) {
        this.storeId = storeId;
        this.productId = productId;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof ProductStockId id && id.storeId == storeId && id.productId == productId;
    }

    @Override
    public int hashCode() {
        return Objects.hash(storeId, productId);
    }
}
