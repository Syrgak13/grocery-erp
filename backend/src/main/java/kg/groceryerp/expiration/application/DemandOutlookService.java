package kg.groceryerp.expiration.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import kg.groceryerp.catalog.api.ProductCatalog;
import kg.groceryerp.catalog.api.ProductSnapshot;
import kg.groceryerp.expiration.api.DemandOutlook;
import kg.groceryerp.expiration.domain.DailyDemand;
import kg.groceryerp.expiration.domain.RiskAssessor;
import kg.groceryerp.expiration.domain.RiskRules;
import kg.groceryerp.inventory.api.ExpiryStock;
import kg.groceryerp.inventory.api.ExpiryStock.BatchStock;
import kg.groceryerp.inventory.api.ExpiryStock.ProductCost;
import kg.groceryerp.returns.api.ReturnFigures;
import kg.groceryerp.sales.api.SalesFigures;
import kg.groceryerp.shared.time.BusinessClock;
import kg.groceryerp.stores.api.StoreDirectory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Реализация {@link DemandOutlook}: одним набором запросов на магазин (AC-REPL-08). */
@Service
public class DemandOutlookService implements DemandOutlook {

    private final ExpiryStock stock;
    private final ProductCatalog catalog;
    private final SalesFigures sales;
    private final ReturnFigures returns;
    private final StoreDirectory stores;
    private final BusinessClock clock;

    public DemandOutlookService(ExpiryStock stock, ProductCatalog catalog, SalesFigures sales, ReturnFigures returns,
                                StoreDirectory stores, BusinessClock clock) {
        this.stock = stock;
        this.catalog = catalog;
        this.sales = sales;
        this.returns = returns;
        this.stores = stores;
        this.clock = clock;
    }

    @Override
    public LocalDate today() {
        return clock.today();
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, ProductOutlook> outlook(long storeId, Collection<Long> productIds) {
        if (productIds.isEmpty()) {
            return Map.of();
        }
        LocalDate today = clock.today();
        var settings = stores.expiryRules(storeId);
        RiskRules rules = new RiskRules(settings.t1Days(), settings.t2Days(), settings.t3Days(),
                settings.riskWindowDays(), settings.blockOnExpiryDay());
        Set<Long> wanted = new HashSet<>(productIds);
        Map<Long, List<BatchStock>> byProduct = new HashMap<>();
        for (BatchStock batch : stock.batchesWithStock(storeId)) {
            if (wanted.contains(batch.productId())) {
                byProduct.computeIfAbsent(batch.productId(), id -> new ArrayList<>()).add(batch);
            }
        }
        Map<Long, ProductSnapshot> products = catalog.snapshots(storeId, wanted);
        Map<Long, ProductCost> costs = stock.productCosts(storeId, wanted);
        LocalDate windowFrom = today.minusDays(rules.windowDays());
        LocalDate windowTo = today.minusDays(1);
        Map<String, BigDecimal> sold = sales.grouped(storeId, windowFrom, windowTo,
                SalesFigures.Grouping.PRODUCT, Map.of()).stream()
                .collect(Collectors.toMap(SalesFigures.Row::key, SalesFigures.Row::quantity));
        Map<String, BigDecimal> returned = returns.grouped(storeId, windowFrom, windowTo,
                SalesFigures.Grouping.PRODUCT, Map.of()).stream()
                .collect(Collectors.toMap(ReturnFigures.Row::key, ReturnFigures.Row::quantity));

        Map<Long, ProductOutlook> result = new HashMap<>();
        for (Long productId : wanted) {
            ProductSnapshot product = products.get(productId);
            if (product == null) {
                continue;
            }
            ProductCost cost = costs.get(productId);
            String key = String.valueOf(productId);
            DailyDemand demand = DailyDemand.of(sold.getOrDefault(key, BigDecimal.ZERO),
                    returned.getOrDefault(key, BigDecimal.ZERO), cost == null ? null : cost.firstReceiptDate(), today,
                    rules.windowDays());
            result.put(productId, project(productId, product, demand, byProduct.getOrDefault(productId, List.of()),
                    today, rules));
        }
        return result;
    }

    private static ProductOutlook project(long productId, ProductSnapshot product, DailyDemand demand,
                                          List<BatchStock> batches, LocalDate today, RiskRules rules) {
        BigDecimal good = BigDecimal.ZERO;
        List<BatchStock> dated = new ArrayList<>();
        for (BatchStock batch : batches) {
            if (batch.blocked()) {
                continue;
            }
            if (product.trackExpiry() && batch.expiryDate() != null) {
                dated.add(batch);
            } else {
                good = good.add(batch.qtyOnHand());
            }
        }
        List<BatchOutlook> outlooks = new ArrayList<>();
        if (!dated.isEmpty()) {
            List<RiskAssessor.BatchInput> inputs = dated.stream()
                    .map(b -> new RiskAssessor.BatchInput(b.batchId(), b.expiryDate(), b.qtyOnHand(), false))
                    .toList();
            var risks = RiskAssessor.assess(inputs, demand.perDay(), "PCS".equals(product.unit()), today, rules);
            for (int i = 0; i < dated.size(); i++) {
                var risk = risks.get(i);
                if (risk.sellDays() <= 0) {
                    continue;
                }
                good = good.add(risk.quantity());
                outlooks.add(new BatchOutlook(risk.batchId(), dated.get(i).expiryDate(), risk.sellDays(),
                        risk.quantity(), risk.riskQty()));
            }
        }
        return new ProductOutlook(productId, demand.perDay(), demand.netSold(), demand.periodDays(),
                good.setScale(3, RoundingMode.HALF_UP), outlooks);
    }
}
