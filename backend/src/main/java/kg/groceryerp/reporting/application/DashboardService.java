package kg.groceryerp.reporting.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import kg.groceryerp.expiration.api.ExpiryOverview;
import kg.groceryerp.finance.api.FinanceReports;
import kg.groceryerp.finance.api.FinanceReports.SalesRow;
import kg.groceryerp.replenishment.api.LowStock;
import kg.groceryerp.sales.api.SalesFigures;
import kg.groceryerp.shared.security.CurrentUser;
import kg.groceryerp.shared.time.BusinessClock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Панели (FR-171, FR-173). Виджеты продаж на панели OWNER (FR-171): сегодня, тот же день прошлой недели и месяц до сегодня. Цифры берутся
 * из того же расчёта, что и отчёт о продажах, поэтому совпадают с ним (AC-DASH-01).
 */
@Service
public class DashboardService {

    public record Figures(LocalDate from, LocalDate to, SalesRow totals) {
    }

    public record OwnerDashboard(LocalDate today, Figures todayFigures, Figures sameDayLastWeek, Figures monthToDate,
                                 List<SalesRow> monthDays) {
    }

    /**
     * Панель STAFF (FR-173): сроки и малый остаток — количества, деньги — только сумма собственных чеков за сегодня
     * (AC-DASH-03). {@code lowStock} — первые {@link #LOW_STOCK_LIMIT}, {@code lowStockTotal} — всего.
     */
    public record StaffDashboard(LocalDate today, ExpiryOverview.Counts expiry, List<LowStock.Item> lowStock,
                                 int lowStockTotal, long ownSaleCount, BigDecimal ownRevenue) {
    }

    public static final int LOW_STOCK_LIMIT = 10;

    private final FinanceReports finance;
    private final SalesFigures sales;
    private final ExpiryOverview expiry;
    private final LowStock lowStock;
    private final BusinessClock clock;

    public DashboardService(FinanceReports finance, SalesFigures sales, ExpiryOverview expiry, LowStock lowStock,
                            BusinessClock clock) {
        this.finance = finance;
        this.sales = sales;
        this.expiry = expiry;
        this.lowStock = lowStock;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public StaffDashboard staff(CurrentUser user) {
        LocalDate today = clock.today();
        long storeId = user.storeId();
        String me = Long.toString(user.userId());
        SalesFigures.Row own = sales.grouped(storeId, today, today, SalesFigures.Grouping.CASHIER, Map.of()).stream()
                .filter(row -> me.equals(row.key()))
                .findFirst().orElse(null);
        List<LowStock.Item> low = lowStock.lowStock(storeId);
        return new StaffDashboard(today, expiry.counts(storeId),
                low.subList(0, Math.min(LOW_STOCK_LIMIT, low.size())), low.size(),
                own == null ? 0 : own.saleCount(), own == null ? BigDecimal.ZERO : own.revenue());
    }

    @Transactional(readOnly = true)
    public OwnerDashboard owner(CurrentUser user) {
        LocalDate today = clock.today();
        LocalDate weekAgo = today.minusWeeks(1);
        LocalDate monthStart = today.withDayOfMonth(1);
        long storeId = user.storeId();
        return new OwnerDashboard(today,
                new Figures(today, today, finance.salesTotals(storeId, today, today)),
                new Figures(weekAgo, weekAgo, finance.salesTotals(storeId, weekAgo, weekAgo)),
                new Figures(monthStart, today, finance.salesTotals(storeId, monthStart, today)),
                finance.sales(storeId, monthStart, today, SalesFigures.Grouping.DAY));
    }
}
