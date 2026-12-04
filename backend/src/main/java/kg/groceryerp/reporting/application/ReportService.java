package kg.groceryerp.reporting.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import kg.groceryerp.finance.api.FinanceReports;
import kg.groceryerp.finance.api.FinanceReports.SalesRow;
import kg.groceryerp.inventory.api.LossFigures;
import kg.groceryerp.sales.api.SalesFigures;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import kg.groceryerp.shared.security.CurrentUser;
import kg.groceryerp.shared.time.BusinessClock;
import kg.groceryerp.shared.time.ReportPeriod;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Управленческие отчёты OWNER (FR-151–FR-157). Экран и CSV-экспорт строятся из одного и того же результата,
 * поэтому суммы совпадают (AC-REP-07).
 */
@Service
public class ReportService {

    /** FR-157: пометка на каждом отчёте и в первой строке экспорта. */
    public static final String DISCLAIMER = "Управленческий отчёт. Не является бухгалтерской или налоговой отчётностью";

    public static final int TOP = 20;

    public record SalesReport(ReportPeriod period, SalesFigures.Grouping groupBy, List<SalesRow> rows, SalesRow totals) {
    }

    public record MarginReport(ReportPeriod period, List<SalesRow> products, List<SalesRow> categories,
                               List<SalesRow> topByProfit, List<SalesRow> topByRevenue, SalesRow totals) {
    }

    public record WriteOffReport(ReportPeriod period, LossFigures.Grouping groupBy, List<FinanceReports.WriteOffRow> rows,
                                 BigDecimal totalCost) {
    }

    public record PnlReport(ReportPeriod period, FinanceReports.Pnl pnl) {
    }

    private final FinanceReports finance;
    private final BusinessClock clock;

    public ReportService(FinanceReports finance, BusinessClock clock) {
        this.finance = finance;
        this.clock = clock;
    }

    public ReportPeriod period(LocalDate from, LocalDate to) {
        return ReportPeriod.resolve(from, to, clock.today());
    }

    /** FR-151 (и FR-152 — те же строки с себестоимостью и прибылью). */
    @Transactional(readOnly = true)
    public SalesReport sales(CurrentUser user, LocalDate from, LocalDate to, SalesFigures.Grouping groupBy) {
        ReportPeriod period = period(from, to);
        SalesFigures.Grouping grouping = groupBy == null ? SalesFigures.Grouping.DAY : groupBy;
        return new SalesReport(period, grouping, finance.sales(user.storeId(), period.from(), period.to(), grouping),
                finance.salesTotals(user.storeId(), period.from(), period.to()));
    }

    /** FR-107: скидки по дням или кассирам; виды — строка, чек, уценка. */
    @Transactional(readOnly = true)
    public SalesReport discounts(CurrentUser user, LocalDate from, LocalDate to, SalesFigures.Grouping groupBy) {
        SalesFigures.Grouping grouping = groupBy == null ? SalesFigures.Grouping.DAY : groupBy;
        if (grouping != SalesFigures.Grouping.DAY && grouping != SalesFigures.Grouping.CASHIER) {
            throw BusinessException.forField(ErrorCode.VALIDATION_FORMAT, "groupBy");
        }
        return sales(user, from, to, grouping);
    }

    /** FR-154: маржинальность товаров и категорий, топ-20 по прибыли и по выручке (AC-REP-10). */
    @Transactional(readOnly = true)
    public MarginReport margin(CurrentUser user, LocalDate from, LocalDate to) {
        ReportPeriod period = period(from, to);
        Comparator<SalesRow> byProfit = Comparator.comparing(SalesRow::grossProfit).reversed()
                .thenComparing(SalesRow::key);
        Comparator<SalesRow> byRevenue = Comparator.comparing(SalesRow::netRevenue).reversed()
                .thenComparing(SalesRow::key);
        List<SalesRow> products = finance.sales(user.storeId(), period.from(), period.to(), SalesFigures.Grouping.PRODUCT)
                .stream().sorted(byProfit).toList();
        List<SalesRow> categories = finance.sales(user.storeId(), period.from(), period.to(), SalesFigures.Grouping.CATEGORY)
                .stream().sorted(byProfit).toList();
        return new MarginReport(period, products, categories, products.stream().limit(TOP).toList(),
                products.stream().sorted(byRevenue).limit(TOP).toList(),
                finance.salesTotals(user.storeId(), period.from(), period.to()));
    }

    /** FR-153. */
    @Transactional(readOnly = true)
    public PnlReport pnl(CurrentUser user, LocalDate from, LocalDate to) {
        ReportPeriod period = period(from, to);
        return new PnlReport(period, finance.pnl(user.storeId(), period.from(), period.to()));
    }

    /** FR-126: списания по причинам, товарам или категориям (AC-WO-06). */
    @Transactional(readOnly = true)
    public WriteOffReport writeOffs(CurrentUser user, LocalDate from, LocalDate to, LossFigures.Grouping groupBy) {
        ReportPeriod period = period(from, to);
        LossFigures.Grouping grouping = groupBy == null ? LossFigures.Grouping.REASON : groupBy;
        return new WriteOffReport(period, grouping,
                finance.writeOffs(user.storeId(), period.from(), period.to(), grouping),
                finance.writeOffTotal(user.storeId(), period.from(), period.to()));
    }
}
