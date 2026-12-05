package kg.groceryerp.inventory.application;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import kg.groceryerp.inventory.api.ExpiryStock;
import kg.groceryerp.inventory.persistence.ExpiryStockQueries;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link ExpiryStock} для модуля expiration. */
@Service
public class ExpiryStockService implements ExpiryStock {

    private final ExpiryStockQueries queries;

    public ExpiryStockService(ExpiryStockQueries queries) {
        this.queries = queries;
    }

    @Override
    @Transactional(readOnly = true)
    public List<BatchStock> batchesWithExpiry(long storeId) {
        return queries.batchesWithExpiry(storeId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<BatchStock> batchesWithStock(long storeId) {
        return queries.batchesWithStock(storeId);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, ProductCost> productCosts(long storeId, Collection<Long> productIds) {
        return queries.productCosts(storeId, productIds);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<BatchStock> batch(long storeId, long batchId) {
        return queries.batch(storeId, batchId);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean writeOffHasBatch(long storeId, long writeOffId, long batchId, String reason) {
        return queries.writeOffHasBatch(storeId, writeOffId, batchId, reason);
    }
}
