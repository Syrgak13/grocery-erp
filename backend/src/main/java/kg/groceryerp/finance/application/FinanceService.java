package kg.groceryerp.finance.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import kg.groceryerp.catalog.api.ProductCatalog;
import kg.groceryerp.expenses.api.ExpenseFigures;
import kg.groceryerp.finance.api.FinanceReports;
import kg.groceryerp.finance.domain.ProfitMath;
import kg.groceryerp.inventory.api.LossFigures;
import kg.groceryerp.returns.api.ReturnFigures;
import kg.groceryerp.sales.api.SalesFigures;
import kg.groceryerp.users.api.UserAccounts;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Сборка финансовых показателей из агрегатов модулей (ALGORITHMS §9.1). */
@Service
public class FinanceService implements FinanceReports {

    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2);

    private final SalesFigures sales;
    private final ReturnFigures returns;
    private final LossFigures losses;
    private final ExpenseFigures expenses;
    private final ProductCatalog catalog;
    private final UserAccounts users;

    public FinanceService(SalesFigures sales, ReturnFigures returns, LossFigures losses, ExpenseFigures expenses, ProductCatalog catalog,
                          UserAccounts users) {
        this.sales = sales;
        this.returns = returns;
        this.losses = losses;
        this.expenses = expenses;
        this.catalog = catalog;
        this.users = users;
    }

    @Override
    @Transactional(readOnly = true)
    public SalesRow salesTotals(long storeId, LocalDate from, LocalDate to) {
        return row(sales.totals(storeId, from, to), returns.totals(storeId, from, to), null);
    }

    @Override
    @Transactional(readOnly = true)
    public List<SalesRow> sales(long storeId, LocalDate from, LocalDate to, SalesFigures.Grouping grouping) {
        Map<Long, ProductCatalog.ProductCategory> categories = grouping == SalesFigures.Grouping.CATEGORY
                ? catalog.productCategories(storeId) : Map.of();
        Map<Long, Long> categoryOf = categoryIds(categories);
        List<SalesFigures.Row> rows = new ArrayList<>(sales.grouped(storeId, from, to, grouping, categoryOf));
        Map<String, ReturnFigures.Row> returned = new LinkedHashMap<>();
        returns.grouped(storeId, from, to, grouping, categoryOf).forEach(r -> returned.put(r.key(), r));
        // Ключ, по которому в периоде были только возвраты (день без продаж, товар прошлого месяца), — отдельной строкой
        Set<String> soldKeys = new HashSet<>();
        rows.forEach(r -> soldKeys.add(r.key()));
        returned.values().stream().filter(r -> !soldKeys.contains(r.key())).forEach(r -> rows.add(noSales(r)));
        if (grouping == SalesFigures.Grouping.DAY) {
            rows.sort(Comparator.comparing(SalesFigures.Row::key));
        }
        Map<String, String> labels = switch (grouping) {
            case CATEGORY -> categoryLabels(categories);
            case CASHIER -> cashierLabels(storeId, rows.stream().map(r -> Long.parseLong(r.key())).toList());
            default -> Map.of();
        };
        return rows.stream().map(r -> row(r, returned.get(r.key()), r.label() != null ? r.label() : labels.get(r.key())))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Pnl pnl(long storeId, LocalDate from, LocalDate to) {
        SalesRow totals = salesTotals(storeId, from, to);
        BigDecimal writeOffs = losses.writeOffTotal(storeId, from, to);
        BigDecimal stockCountNet = losses.stockCountNet(storeId, from, to);
        Losses lossTotals = new Losses(writeOffs, stockCountNet, writeOffs.add(stockCountNet));
        List<ExpenseLine> byCategory = expenses.totalsByCategory(storeId, from, to).stream()
                .map(e -> new ExpenseLine(e.categoryId(), e.name(), e.amount())).toList();
        BigDecimal expenseTotal = byCategory.stream().map(ExpenseLine::amount)
                .reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
        return new Pnl(from, to, totals.grossSales(), totals.discounts(), totals.salesRevenue(), totals.returns(),
                totals.netRevenue(), totals.costOfSales(), totals.grossProfit(), totals.grossMarginPct(), lossTotals,
                expenseTotal, byCategory,
                ProfitMath.operatingProfit(totals.grossProfit(), lossTotals.total(), expenseTotal));
    }

    @Override
    @Transactional(readOnly = true)
    public List<WriteOffRow> writeOffs(long storeId, LocalDate from, LocalDate to, LossFigures.Grouping grouping) {
        Map<Long, ProductCatalog.ProductCategory> categories = grouping == LossFigures.Grouping.CATEGORY
                ? catalog.productCategories(storeId) : Map.of();
        Map<String, String> labels = categoryLabels(categories);
        return losses.writeOffs(storeId, from, to, grouping, categoryIds(categories)).stream()
                .map(r -> new WriteOffRow(r.key(), r.label() != null ? r.label()
                        : grouping == LossFigures.Grouping.CATEGORY ? labels.get(r.key()) : null,
                        r.unit(), r.documents(), r.quantity(), r.cost()))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public BigDecimal writeOffTotal(long storeId, LocalDate from, LocalDate to) {
        return losses.writeOffTotal(storeId, from, to);
    }

    /**
     * Строка отчёта: продажи периода минус возвраты периода (ALGORITHMS §9.1). {@code ret} — {@code null}, если
     * возвратов по ключу не было.
     */
    private static SalesRow row(SalesFigures.Row r, ReturnFigures.Row ret, String label) {
        BigDecimal refunds = ret == null ? ZERO : ret.refund();
        BigDecimal returnedCost = ret == null ? ZERO : ret.cost();
        BigDecimal returnedDiscounts = ret == null ? ZERO : ret.discounts();
        BigDecimal quantity = ret == null || r.quantity() == null ? r.quantity() : r.quantity().subtract(ret.quantity());
        BigDecimal net = ProfitMath.netRevenue(r.revenue(), refunds);
        BigDecimal cost = r.cost().subtract(returnedCost);
        BigDecimal profit = ProfitMath.grossProfit(net, cost);
        return new SalesRow(r.key(), label, r.unit() != null ? r.unit() : ret == null ? null : ret.unit(), r.saleCount(),
                quantity, r.gross(), r.markdown(), r.lineDiscounts(), r.receiptDiscounts(), r.discounts(), r.revenue(),
                refunds, net, ProfitMath.averageCheck(r.revenue(), r.saleCount()), cost, profit,
                ProfitMath.marginPct(profit, net), ret == null ? 0 : ret.returnCount(), returnedDiscounts,
                r.discounts().subtract(returnedDiscounts));
    }

    /** Нулевые продажи для ключа, по которому были только возвраты. */
    private static SalesFigures.Row noSales(ReturnFigures.Row r) {
        return new SalesFigures.Row(r.key(), r.label(), r.unit(), 0, BigDecimal.ZERO.setScale(3), ZERO, ZERO, ZERO, ZERO,
                ZERO, ZERO);
    }

    private static Map<Long, Long> categoryIds(Map<Long, ProductCatalog.ProductCategory> categories) {
        Map<Long, Long> result = new HashMap<>();
        categories.forEach((productId, c) -> result.put(productId, c.categoryId() == null ? 0L : c.categoryId()));
        return result;
    }

    private static Map<String, String> categoryLabels(Map<Long, ProductCatalog.ProductCategory> categories) {
        Map<String, String> result = new HashMap<>();
        categories.values().forEach(c -> {
            if (c.categoryId() != null) {
                result.put(c.categoryId().toString(), c.name());
            }
        });
        return result;
    }

    private Map<String, String> cashierLabels(long storeId, Collection<Long> ids) {
        Map<String, String> result = new HashMap<>();
        users.fullNames(storeId, ids).forEach((id, name) -> result.put(id.toString(), name));
        return result;
    }
}
