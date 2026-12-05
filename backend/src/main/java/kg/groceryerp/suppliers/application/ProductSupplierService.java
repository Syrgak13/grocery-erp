package kg.groceryerp.suppliers.application;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import kg.groceryerp.suppliers.api.ProductSuppliers;
import kg.groceryerp.suppliers.persistence.ProductSupplierQueries;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Связь товар–поставщик (FR-044). Существование товара и поставщика проверяет вызывающий и внешние ключи. */
@Service
public class ProductSupplierService implements ProductSuppliers {

    private final ProductSupplierQueries queries;

    public ProductSupplierService(ProductSupplierQueries queries) {
        this.queries = queries;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Link> links(long storeId) {
        return queries.links(storeId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Link> linksOf(long storeId, long productId) {
        return queries.linksOf(storeId, productId);
    }

    @Override
    @Transactional
    public void recordPurchase(long storeId, long productId, long supplierId, BigDecimal unitCost, Instant at) {
        queries.recordPurchase(storeId, productId, supplierId, unitCost, at);
    }

    @Override
    @Transactional
    public void setLeadTime(long storeId, long productId, long supplierId, Integer leadTimeDays) {
        queries.setLeadTime(storeId, productId, supplierId, leadTimeDays);
    }
}
