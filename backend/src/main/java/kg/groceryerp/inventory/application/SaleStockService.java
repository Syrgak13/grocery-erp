package kg.groceryerp.inventory.application;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import kg.groceryerp.catalog.api.ProductCatalog;
import kg.groceryerp.inventory.api.StockReceiving.DocumentRef;
import kg.groceryerp.inventory.api.StockSelling;
import kg.groceryerp.inventory.domain.Batch;
import kg.groceryerp.inventory.domain.MovementType;
import kg.groceryerp.inventory.domain.SalePlanner;
import kg.groceryerp.inventory.persistence.BatchRepository;
import kg.groceryerp.inventory.persistence.ProductStockRepository;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Расход продажей (ALGORITHMS §5.2, шаги 5–8). Себестоимость строки — средняя товара под блокировкой
 * (BR-007); партии выбирает {@link SalePlanner}.
 */
@Service
public class SaleStockService implements StockSelling {

    private final StockLedger ledger;
    private final BatchRepository batches;
    private final ProductStockRepository stocks;
    private final ProductCatalog catalog;

    public SaleStockService(StockLedger ledger, BatchRepository batches, ProductStockRepository stocks,
                            ProductCatalog catalog) {
        this.ledger = ledger;
        this.batches = batches;
        this.stocks = stocks;
        this.catalog = catalog;
    }

    @Override
    @Transactional(readOnly = true)
    public List<LinePlan> plan(long storeId, Rules rules, List<Demand> demands) {
        Set<Long> productIds = productIds(demands);
        checkManualBatches(storeId, demands);
        List<Batch> found = batches.findWithStockOf(storeId, productIds);
        Map<Long, BigDecimal> costs = new HashMap<>();
        stocks.findAll(storeId, productIds).forEach(s -> costs.put(s.getProductId(), s.getAvgCost()));
        return withCosts(SalePlanner.plan(demands, found, rules.today(), rules.blockOnExpiryDay(), names(storeId, productIds)),
                costs);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public List<LinePlan> sell(long storeId, long userId, Rules rules, DocumentRef document, List<Demand> demands,
                               Map<Integer, Long> lineIds) {
        Set<Long> productIds = productIds(demands);
        checkManualBatches(storeId, demands);
        Map<Long, String> names = names(storeId, productIds);
        StockSession session = ledger.open(storeId, userId, rules.today(), document, productIds, List.of(), true);
        List<Batch> locked = productIds.stream().flatMap(id -> session.batchesOf(id).stream()).toList();
        var planned = SalePlanner.plan(demands, locked, rules.today(), rules.blockOnExpiryDay(), names);
        Map<Long, BigDecimal> costs = new HashMap<>();
        productIds.forEach(id -> costs.put(id, session.avgCost(id)));
        for (SalePlanner.Planned line : planned) {
            Long lineId = lineIds.get(line.demand().lineNo());
            for (Part part : line.parts()) {
                session.issue(session.batch(part.batchId()), part.quantity(), MovementType.SALE, lineId);
            }
        }
        ledger.close(session);
        return withCosts(planned, costs);
    }

    private static Set<Long> productIds(List<Demand> demands) {
        return demands.stream().map(Demand::productId).collect(Collectors.toCollection(TreeSet::new));
    }

    /** Ручная партия должна быть партией этого товара в этом магазине, иначе 404 у поля (NFR-033). */
    private void checkManualBatches(long storeId, List<Demand> demands) {
        List<Long> manual = demands.stream().map(Demand::manualBatchId).filter(java.util.Objects::nonNull).toList();
        if (manual.isEmpty()) {
            return;
        }
        Map<Long, Long> productOf = new HashMap<>();
        batches.refsInStore(storeId, manual).forEach(ref -> productOf.put(ref.id(), ref.productId()));
        for (int i = 0; i < demands.size(); i++) {
            Demand demand = demands.get(i);
            if (demand.manualBatchId() != null
                    && !java.util.Objects.equals(productOf.get(demand.manualBatchId()), demand.productId())) {
                throw BusinessException.forField(ErrorCode.NOT_FOUND, "lines[" + i + "].manualBatchId");
            }
        }
    }

    private Map<Long, String> names(long storeId, Set<Long> productIds) {
        Map<Long, String> names = new HashMap<>();
        catalog.snapshots(storeId, productIds).forEach((id, p) -> names.put(id, p.name()));
        return names;
    }

    private static List<LinePlan> withCosts(List<SalePlanner.Planned> planned, Map<Long, BigDecimal> costs) {
        List<LinePlan> result = new ArrayList<>();
        for (SalePlanner.Planned line : planned) {
            BigDecimal cost = costs.get(line.demand().productId());
            result.add(new LinePlan(line.demand().lineNo(), line.demand().productId(),
                    cost == null ? BigDecimal.ZERO : cost, line.parts()));
        }
        return result;
    }
}
