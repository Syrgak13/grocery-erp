package kg.groceryerp.reporting.application;

import java.time.LocalDate;
import java.util.List;
import kg.groceryerp.finance.api.FinanceReports;
import kg.groceryerp.finance.api.FinanceReports.SalesRow;
import kg.groceryerp.sales.api.SalesFigures;
import kg.groceryerp.shared.security.CurrentUser;
import kg.groceryerp.shared.time.BusinessClock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Виджеты продаж на панели OWNER (FR-171): сегодня, тот же день прошлой недели и месяц до сегодня. Цифры берутся
 * из того же расчёта, что и отчёт о продажах, поэтому совпадают с ним (AC-DASH-01).
 */
@Service
public class DashboardService {

    public record Figures(LocalDate from, LocalDate to, SalesRow totals) {
    }

    public record OwnerDashboard(LocalDate today, Figures todayFigures, Figures sameDayLastWeek, Figures monthToDate,
                                 List<SalesRow> monthDays) {
    }

    private final FinanceReports finance;
    private final BusinessClock clock;

    public DashboardService(FinanceReports finance, BusinessClock clock) {
        this.finance = finance;
        this.clock = clock;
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
