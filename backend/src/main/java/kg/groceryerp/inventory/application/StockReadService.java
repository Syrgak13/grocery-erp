package kg.groceryerp.inventory.application;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import kg.groceryerp.catalog.api.ProductStockView;
import kg.groceryerp.inventory.domain.Batch;
import kg.groceryerp.inventory.domain.ProductStock;
import kg.groceryerp.inventory.domain.StockMovement;
import kg.groceryerp.inventory.persistence.BatchRepository;
import kg.groceryerp.inventory.persistence.ProductStockRepository;
import kg.groceryerp.inventory.persistence.StockMovementRepository;
import kg.groceryerp.inventory.persistence.StockQueries;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import kg.groceryerp.shared.security.CurrentUser;
import kg.groceryerp.shared.time.BusinessClock;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Чтение остатков, партий и движений (FR-062, FR-072, FR-074). Ничего не меняет. */
@Service
public class StockReadService implements ProductStockView {

    private final ProductStockRepository stocks;
    private final BatchRepository batches;
    private final StockMovementRepository movements;
    private final StockQueries queries;
    private final BusinessClock clock;

    public StockReadService(ProductStockRepository stocks, BatchRepository batches, StockMovementRepository movements,
                            StockQueries queries, BusinessClock clock) {
        this.stocks = stocks;
        this.batches = batches;
        this.movements = movements;
        this.queries = queries;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, StockSummary> summaries(long storeId, Collection<Long> productIds) {
        if (productIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, BigDecimal> available = queries.available(storeId, productIds, clock.today());
        Map<Long, StockSummary> result = new HashMap<>();
        for (ProductStock stock : stocks.findAll(storeId, productIds)) {
            BigDecimal free = available.getOrDefault(stock.getProductId(), BigDecimal.ZERO).setScale(3);
            result.put(stock.getProductId(), new StockSummary(stock.getQtyOnHand().setScale(3), free, stock.getAvgCost(),
                    stock.getLastPurchasePrice()));
        }
        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public Set<Long> productsWithAvailableStock(long storeId) {
        return queries.productsWithAvailable(storeId, clock.today());
    }

    @Transactional(readOnly = true)
    public List<Batch> batchesOf(CurrentUser user, long productId, boolean all) {
        return batches.listForProduct(user.storeId(), productId, all);
    }

    @Transactional(readOnly = true)
    public Batch batch(CurrentUser user, long id) {
        return batches.findInStore(user.storeId(), id).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }

    @Transactional(readOnly = true)
    public Map<Long, Batch> batchesById(long storeId, Collection<Long> ids) {
        Map<Long, Batch> result = new HashMap<>();
        if (!ids.isEmpty()) {
            batches.findAllInStore(storeId, ids).forEach(b -> result.put(b.getId(), b));
        }
        return result;
    }

    @Transactional(readOnly = true)
    public Page<StockMovement> movements(CurrentUser user, Long productId, Long batchId, int page, int size) {
        return movements.search(user.storeId(), productId, batchId, PageRequest.of(page, size));
    }

    public java.time.LocalDate today() {
        return clock.today();
    }
}
